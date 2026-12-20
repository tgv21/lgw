package com.lgw.core.application;

import com.lgw.core.config.ConfigurationValidator;
import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.TeamAssigner;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.protocol.CreateGameMessage;
import com.lgw.core.protocol.EventRejectedMessage;
import com.lgw.core.protocol.GameRejectedMessage;
import com.lgw.core.protocol.KillPlayerMessage;
import com.lgw.core.protocol.OutgoingMessage;
import com.lgw.core.session.GameManager;
import com.lgw.core.testsupport.RecordingGameListener;
import com.lgw.core.testsupport.RecordingGameListener.Accepted;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandHandlerTest {

    private static final List<String> PLAYERS = List.of("p1", "p2", "p3", "p4", "p5");
    private static final Map<String, Integer> TEAMS = Map.of("VILLAGER", 3, "WEREWOLF", 2);

    private RecordingGameListener listener;
    private GameManager manager;
    private CommandHandler handler;

    @BeforeEach
    void setUp() {
        listener = new RecordingGameListener();
        manager = new GameManager(new ConfigurationValidator(), new TeamAssigner(new Random(5)), listener);
        handler = new CommandHandler(manager);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        manager.shutdown(Duration.ofSeconds(5));
    }

    private Optional<OutgoingMessage> create(String gameId, List<String> players, Map<String, Integer> teams) {
        return handler.handle(new CreateGameMessage(gameId, players, teams));
    }

    private void assertGameRejected(Optional<OutgoingMessage> reply, String gameId, String reason) {
        assertEquals(Optional.of(new GameRejectedMessage(gameId, reason)), reply);
    }

    private void assertKillRejected(Optional<OutgoingMessage> reply, String gameId, String reason) {
        assertEquals(Optional.of(new EventRejectedMessage(gameId, "KILL_PLAYER", reason)), reply);
    }

    @Test
    void startsAGameWithoutImmediateReply() {
        assertEquals(Optional.empty(), create("g1", PLAYERS, TEAMS));

        Map<PlayerId, Team> assignments = listener.awaitStarted(GameId.of("g1")).assignments();
        assertEquals(5, assignments.size());
        assertTrue(manager.isRunning(GameId.of("g1")));
    }

    @Test
    void rejectsAMissingGameId() {
        assertGameRejected(create(null, PLAYERS, TEAMS), null, "game id is missing");
        assertGameRejected(create("  ", PLAYERS, TEAMS), "  ", "game id is missing");
    }

    @Test
    void rejectsAnUnknownTeam() {
        assertGameRejected(create("g1", PLAYERS, Map.of("VILLAGER", 3, "VAMPIRE", 2)), "g1", "unknown team: VAMPIRE");
    }

    @Test
    void rejectsAMissingTeamName() {
        Map<String, Integer> teams = new HashMap<>();
        teams.put(null, 2);
        teams.put("VILLAGER", 3);
        assertGameRejected(create("g1", PLAYERS, teams), "g1", "unknown team: null");
    }

    @Test
    void rejectsABlankPlayerId() {
        assertGameRejected(create("g1", List.of("p1", " "), Map.of("VILLAGER", 1, "WEREWOLF", 1)),
                "g1", "player id must not be blank");
    }

    @Test
    void reportsGameRuleViolations() {
        assertGameRejected(create("g1", null, TEAMS), "g1", "player list is empty");
        assertGameRejected(create("g1", Arrays.asList("p1", null), Map.of("VILLAGER", 1, "WEREWOLF", 1)),
                "g1", "player list contains a missing id");
        assertGameRejected(create("g1", PLAYERS, null), "g1", "team composition is empty");
        assertGameRejected(create("g1", PLAYERS, Map.of("VILLAGER", 5)), "g1", "at least 2 teams are required");
        assertGameRejected(create("g1", List.of("p1", "p1"), Map.of("VILLAGER", 1, "WEREWOLF", 1)),
                "g1", "duplicate player id: p1");
        assertFalse(manager.isRunning(GameId.of("g1")));
    }

    @Test
    void rejectsADuplicateGame() {
        create("g1", PLAYERS, TEAMS);

        assertGameRejected(create("g1", PLAYERS, TEAMS), "g1", "game id already in use: g1");
    }

    @Test
    void rejectsGamesWhileTheCoreShutsDown() throws InterruptedException {
        manager.shutdown(Duration.ofSeconds(5));

        assertGameRejected(create("g1", PLAYERS, TEAMS), "g1", "core is shutting down");
    }

    @Test
    void forwardsAKillToTheGame() {
        create("g1", PLAYERS, TEAMS);

        assertEquals(Optional.empty(), handler.handle(new KillPlayerMessage("g1", "p3")));

        Accepted accepted = listener.await(Accepted.class, a -> a.gameId().equals(GameId.of("g1")));
        assertEquals(new KillPlayerEvent(PlayerId.of("p3")), accepted.event());
    }

    @Test
    void rejectsAKillWithoutGameId() {
        assertKillRejected(handler.handle(new KillPlayerMessage(null, "p1")), null, "game id is missing");
        assertKillRejected(handler.handle(new KillPlayerMessage("", "p1")), "", "game id is missing");
    }

    @Test
    void rejectsAKillWithoutTarget() {
        create("g1", PLAYERS, TEAMS);

        assertKillRejected(handler.handle(new KillPlayerMessage("g1", null)), "g1", "target is missing");
        assertKillRejected(handler.handle(new KillPlayerMessage("g1", " ")), "g1", "target is missing");
    }

    @Test
    void rejectsAKillInAnUnknownGame() {
        assertKillRejected(handler.handle(new KillPlayerMessage("nope", "p1")), "nope", "unknown game: nope");
    }

    @Test
    void validatesItsArguments() {
        assertThrows(NullPointerException.class, () -> new CommandHandler(null));
        assertThrows(NullPointerException.class, () -> handler.handle(null));
    }
}
