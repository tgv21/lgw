package com.lgw.core.application;

import com.lgw.core.game.event.SendCoupleMessageEvent;
import com.lgw.core.protocol.SendCoupleMessageMessage;
import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
import com.lgw.core.role.RoleCatalog;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.protocol.CreateGameMessage;
import com.lgw.core.protocol.EventRejectedMessage;
import com.lgw.core.protocol.GameListMessage;
import com.lgw.core.protocol.GameRejectedMessage;
import com.lgw.core.protocol.GetMarksMessage;
import com.lgw.core.protocol.GetMapMessage;
import com.lgw.core.protocol.KillPlayerMessage;
import com.lgw.core.protocol.ListGamesMessage;
import com.lgw.core.protocol.ListMapsMessage;
import com.lgw.core.protocol.ListRolesMessage;
import com.lgw.core.protocol.MapListMessage;
import com.lgw.core.protocol.MapNotFoundMessage;
import com.lgw.core.protocol.MovePlayerMessage;
import com.lgw.core.protocol.OutgoingMessage;
import com.lgw.core.protocol.QueryRejectedMessage;
import com.lgw.core.protocol.UseAbilityMessage;
import com.lgw.core.session.GameManager;
import com.lgw.core.testsupport.ManualPhaseScheduler;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.RecordingGameListener;
import com.lgw.core.testsupport.TestEngine;
import com.lgw.core.testsupport.TestMaps;
import com.lgw.core.testsupport.RecordingGameListener.Accepted;
import com.lgw.core.testsupport.RecordingGameListener.Marks;
import com.lgw.core.testsupport.RecordingGameListener.Rejected;
import com.lgw.core.testsupport.RecordingGameListener.Started;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandHandlerTest {

    private static final List<String> PLAYERS = List.of("p1", "p2", "p3", "p4", "p5");
    private static final Map<String, Integer> ROLES = Map.of("villager", 3, "werewolf", 2);
    private static final int PHASE = 90;

    private RecordingGameListener listener;
    private GameManager manager;
    private ManualPhaseScheduler scheduler;
    private CommandHandler handler;

    @BeforeEach
    void setUp() {
        listener = new RecordingGameListener();
        scheduler = new ManualPhaseScheduler();
        manager = TestEngine.gameManager(TestMaps.catalog(), 5, new MutableClock(), listener, scheduler);
        handler = new CommandHandler(manager, TestMaps.catalog(), RoleCatalog.standard());
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        manager.shutdown(Duration.ofSeconds(5));
    }

    private Optional<OutgoingMessage> create(String gameId, List<String> players, Map<String, Integer> roles) {
        return handler.handle(new CreateGameMessage(gameId, TestMaps.LINE, players, roles, PHASE));
    }

    private void assertAbilityRejected(Optional<OutgoingMessage> reply, String gameId, String reason) {
        assertEquals(Optional.of(new EventRejectedMessage(gameId, "USE_ABILITY", reason)), reply);
    }

    private void assertMoveRejected(Optional<OutgoingMessage> reply, String gameId, String reason) {
        assertEquals(Optional.of(new EventRejectedMessage(gameId, "MOVE_PLAYER", reason)), reply);
    }

    private void assertGameRejected(Optional<OutgoingMessage> reply, String gameId, String reason) {
        assertEquals(Optional.of(new GameRejectedMessage(gameId, reason)), reply);
    }

    private void assertKillRejected(Optional<OutgoingMessage> reply, String gameId, String reason) {
        assertEquals(Optional.of(new EventRejectedMessage(gameId, "KILL_PLAYER", reason)), reply);
    }

    @Test
    void startsAGameWithoutImmediateReply() {
        assertEquals(Optional.empty(), create("g1", PLAYERS, ROLES));

        Map<PlayerId, Team> assignments = listener.awaitStarted(GameId.of("g1")).teams();
        assertEquals(5, assignments.size());
        assertTrue(manager.isRunning(GameId.of("g1")));
    }

    @Test
    void rejectsAMissingGameId() {
        assertGameRejected(create(null, PLAYERS, ROLES), null, "game id is missing");
        assertGameRejected(create("  ", PLAYERS, ROLES), "  ", "game id is missing");
    }

    @Test
    void rejectsAnUnknownRole() {
        assertGameRejected(create("g1", PLAYERS, Map.of("villager", 3, "vampire", 2)), "g1", "unknown role: vampire");
    }

    @Test
    void rejectsAMissingRoleName() {
        Map<String, Integer> roles = new HashMap<>();
        roles.put(null, 2);
        roles.put("villager", 3);
        assertGameRejected(create("g1", PLAYERS, roles), "g1", "role composition contains a missing role");
    }

    @Test
    void rejectsABlankPlayerId() {
        assertGameRejected(create("g1", List.of("p1", " "), Map.of("villager", 1, "werewolf", 1)),
                "g1", "player id must not be blank");
    }

    @Test
    void reportsGameRuleViolations() {
        assertGameRejected(create("g1", null, ROLES), "g1", "player list is empty");
        assertGameRejected(create("g1", Arrays.asList("p1", null), Map.of("villager", 1, "werewolf", 1)),
                "g1", "player list contains a missing id");
        assertGameRejected(create("g1", PLAYERS, null), "g1", "role composition is empty");
        assertGameRejected(create("g1", PLAYERS, Map.of("villager", 5)), "g1", "at least 2 teams are required");
        assertGameRejected(create("g1", List.of("p1", "p1"), Map.of("villager", 1, "werewolf", 1)),
                "g1", "duplicate player id: p1");
        assertFalse(manager.isRunning(GameId.of("g1")));
    }

    @Test
    void rejectsADuplicateGame() {
        create("g1", PLAYERS, ROLES);

        assertGameRejected(create("g1", PLAYERS, ROLES), "g1", "game id already in use: g1");
    }

    @Test
    void rejectsGamesWhileTheCoreShutsDown() throws InterruptedException {
        manager.shutdown(Duration.ofSeconds(5));

        assertGameRejected(create("g1", PLAYERS, ROLES), "g1", "core is shutting down");
    }

    @Test
    void forwardsAKillToTheGame() {
        create("g1", PLAYERS, ROLES);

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
        create("g1", PLAYERS, ROLES);

        assertKillRejected(handler.handle(new KillPlayerMessage("g1", null)), "g1", "target is missing");
        assertKillRejected(handler.handle(new KillPlayerMessage("g1", " ")), "g1", "target is missing");
    }

    @Test
    void rejectsAKillInAnUnknownGame() {
        assertKillRejected(handler.handle(new KillPlayerMessage("nope", "p1")), "nope", "unknown game: nope");
    }

    @Test
    void passesTheMapToTheGame() {
        create("g1", PLAYERS, ROLES);

        assertEquals(TestMaps.LINE, listener.awaitStarted(GameId.of("g1")).start().mapName());
    }

    @Test
    void rejectsAGameWithoutMapOrWithAnUnknownMap() {
        assertGameRejected(handler.handle(new CreateGameMessage("g1", null, PLAYERS, ROLES, PHASE)), "g1",
                "map is missing");
        assertGameRejected(handler.handle(new CreateGameMessage("g1", "atlantis", PLAYERS, ROLES, PHASE)),
                "g1", "unknown map: atlantis");
    }

    @Test
    void rejectsAGameWithoutValidPhaseDuration() {
        assertGameRejected(handler.handle(new CreateGameMessage("g1", TestMaps.LINE, PLAYERS, ROLES, null)), "g1",
                "phase duration is missing");
        assertGameRejected(handler.handle(new CreateGameMessage("g1", TestMaps.LINE, PLAYERS, ROLES, 0)), "g1",
                "phase duration must be at least 60 seconds");
        assertGameRejected(handler.handle(new CreateGameMessage("g1", TestMaps.LINE, PLAYERS, ROLES, 59)), "g1",
                "phase duration must be at least 60 seconds");
    }

    @Test
    void passesTheRolesAndThePhaseDurationToTheGame() {
        create("g1", PLAYERS, ROLES);

        Started started = listener.awaitStarted(GameId.of("g1"));
        assertEquals(2, started.roles().values().stream().filter(StandardRoles.WEREWOLF::equals).count());
        assertEquals(Duration.ofSeconds(PHASE), started.start().phaseDuration());
    }

    @Test
    void passesTheMoveCooldownToTheGame() {
        create("g1", PLAYERS, ROLES);
        handler.handle(new CreateGameMessage("g2", TestMaps.LINE, PLAYERS, ROLES, PHASE, 5));

        assertEquals(Duration.ofSeconds(20), listener.awaitStarted(GameId.of("g1")).start().moveCooldown());
        assertEquals(Duration.ofSeconds(5), listener.awaitStarted(GameId.of("g2")).start().moveCooldown());
    }

    @Test
    void rejectsAGameWithAMoveCooldownOutOfBounds() {
        for (int seconds : new int[] {0, PHASE + 1}) {
            assertGameRejected(handler.handle(new CreateGameMessage("g1", TestMaps.LINE, PLAYERS, ROLES, PHASE, seconds)),
                    "g1", "move cooldown must be between 1 and " + PHASE + " seconds (the phase duration)");
        }
    }

    @Test
    void forwardsAMarksRequestToTheGame() {
        create("g1", PLAYERS, ROLES);
        listener.awaitStarted(GameId.of("g1"));

        assertEquals(Optional.empty(), handler.handle(new GetMarksMessage("g1")));

        Marks marks = listener.await(Marks.class, m -> m.gameId().equals(GameId.of("g1")));
        assertEquals(Map.of(), marks.report().marks());
    }

    @Test
    void rejectsAMarksRequestWithoutGame() {
        assertEquals(Optional.of(new QueryRejectedMessage(null, "GET_MARKS", "game id is missing")),
                handler.handle(new GetMarksMessage(null)));
        assertEquals(Optional.of(new QueryRejectedMessage(" ", "GET_MARKS", "game id is missing")),
                handler.handle(new GetMarksMessage(" ")));
        assertEquals(Optional.of(new QueryRejectedMessage("nope", "GET_MARKS", "unknown game: nope")),
                handler.handle(new GetMarksMessage("nope")));
    }

    @Test
    void forwardsAnAbilityToTheGame() {
        create("g1", PLAYERS, ROLES);
        Started started = listener.awaitStarted(GameId.of("g1"));
        String werewolf = started.roles().entrySet().stream()
                .filter(e -> e.getValue() == StandardRoles.WEREWOLF).findFirst().orElseThrow().getKey().value();

        assertEquals(Optional.empty(), handler.handle(new UseAbilityMessage("g1", werewolf, "MARK", "p9")));

        Rejected rejected = listener.await(Rejected.class, r -> r.gameId().equals(GameId.of("g1")));
        assertEquals(new UseAbilityEvent(PlayerId.of(werewolf), Ability.MARK, PlayerId.of("p9")), rejected.event());
    }

    @Test
    void forwardsAnAbilityWithoutTarget() {
        create("g1", PLAYERS, ROLES);
        listener.awaitStarted(GameId.of("g1"));

        handler.handle(new UseAbilityMessage("g1", "p1", "MARK", " "));

        Rejected rejected = listener.await(Rejected.class, r -> r.gameId().equals(GameId.of("g1")));
        assertEquals(new UseAbilityEvent(PlayerId.of("p1"), Ability.MARK, null), rejected.event());
    }

    @Test
    void rejectsIncompleteOrUnknownAbilities() {
        assertAbilityRejected(handler.handle(new UseAbilityMessage(null, "p1", "MARK", "p2")), null,
                "game id is missing");
        assertAbilityRejected(handler.handle(new UseAbilityMessage("g1", "", "MARK", "p2")), "g1",
                "player id is missing");
        assertAbilityRejected(handler.handle(new UseAbilityMessage("g1", "p1", null, "p2")), "g1",
                "ability is missing");
        assertAbilityRejected(handler.handle(new UseAbilityMessage("g1", "p1", "FLY", "p2")), "g1",
                "unknown ability: FLY");
        assertAbilityRejected(handler.handle(new UseAbilityMessage("nope", "p1", "MARK", "p2")), "nope",
                "unknown game: nope");
    }

    @Test
    void listsTheRoles() {
        assertEquals(Optional.of(RoleViews.list(RoleCatalog.standard())), handler.handle(new ListRolesMessage()));
    }

    @Test
    void forwardsAMoveToTheGame() {
        create("g1", PLAYERS, ROLES);

        assertEquals(Optional.empty(), handler.handle(new MovePlayerMessage("g1", "p1", "b")));

        Accepted accepted = listener.await(Accepted.class, a -> a.gameId().equals(GameId.of("g1")));
        assertEquals(new MovePlayerEvent(PlayerId.of("p1"), "b"), accepted.event());
    }

    @Test
    void rejectsIncompleteMoves() {
        assertMoveRejected(handler.handle(new MovePlayerMessage(null, "p1", "b")), null, "game id is missing");
        assertMoveRejected(handler.handle(new MovePlayerMessage("g1", " ", "b")), "g1", "player id is missing");
        assertMoveRejected(handler.handle(new MovePlayerMessage("g1", "p1", null)), "g1", "destination is missing");
    }

    @Test
    void rejectsAMoveInAnUnknownGame() {
        assertMoveRejected(handler.handle(new MovePlayerMessage("nope", "p1", "b")), "nope", "unknown game: nope");
    }

    @Test
    void listsTheRunningGames() {
        assertEquals(Optional.of(new GameListMessage(List.of())), handler.handle(new ListGamesMessage()));

        create("g2", PLAYERS, ROLES);
        create("g1", PLAYERS, ROLES);

        assertEquals(Optional.of(new GameListMessage(List.of("g1", "g2"))), handler.handle(new ListGamesMessage()));
    }

    @Test
    void listsTheMaps() {
        assertEquals(Optional.of(new MapListMessage(List.of(new MapListMessage.MapSummary(
                        "line", "test line", List.of(2, 3, 4, 5, 6, 7, 8, 9, 10))))),
                handler.handle(new ListMapsMessage()));
    }

    @Test
    void describesAMap() {
        Optional<OutgoingMessage> reply = handler.handle(new GetMapMessage("line"));

        assertEquals(Optional.of(MapViews.details(TestMaps.line())), reply);
    }

    @Test
    void reportsAnUnknownOrMissingMap() {
        assertEquals(Optional.of(new MapNotFoundMessage("atlantis", "unknown map: atlantis")),
                handler.handle(new GetMapMessage("atlantis")));
        assertEquals(Optional.of(new MapNotFoundMessage(null, "map is missing")),
                handler.handle(new GetMapMessage(null)));
    }

    @Test
    void validatesItsArguments() {
        RoleCatalog roles = RoleCatalog.standard();
        assertThrows(NullPointerException.class, () -> new CommandHandler(null, TestMaps.catalog(), roles));
        assertThrows(NullPointerException.class, () -> new CommandHandler(manager, null, roles));
        assertThrows(NullPointerException.class, () -> new CommandHandler(manager, TestMaps.catalog(), null));
        assertThrows(NullPointerException.class, () -> handler.handle(null));
    }

    @Test
    void forwardsTheSecondTargetAndTheRoleOfAnAbility() {
        create("g1", PLAYERS, ROLES);
        listener.awaitStarted(GameId.of("g1"));

        handler.handle(new UseAbilityMessage("g1", "p1", "PAIR", "p2", "p3", "seer", "square"));

        Rejected rejected = listener.await(Rejected.class, r -> r.gameId().equals(GameId.of("g1")));
        assertEquals(new UseAbilityEvent(PlayerId.of("p1"), Ability.PAIR, PlayerId.of("p2"), PlayerId.of("p3"), "seer",
                "square"),
                rejected.event());
    }

    @Test
    void treatsABlankSecondTargetRoleOrPlaceAsMissing() {
        create("g1", PLAYERS, ROLES);
        listener.awaitStarted(GameId.of("g1"));

        handler.handle(new UseAbilityMessage("g1", "p1", "GUESS", "p2", " ", "", " "));

        Rejected rejected = listener.await(Rejected.class, r -> r.gameId().equals(GameId.of("g1")));
        assertEquals(new UseAbilityEvent(PlayerId.of("p1"), Ability.GUESS, PlayerId.of("p2")), rejected.event());
    }

    @Test
    void forwardsACoupleMessageToTheGame() {
        create("g1", PLAYERS, ROLES);
        listener.awaitStarted(GameId.of("g1"));

        assertEquals(Optional.empty(), handler.handle(new SendCoupleMessageMessage("g1", "p1", "hello")));

        Rejected rejected = listener.await(Rejected.class, r -> r.gameId().equals(GameId.of("g1")));
        assertEquals(new SendCoupleMessageEvent(PlayerId.of("p1"), "hello"), rejected.event());
        assertEquals("player p1 is not a lover of a couple", rejected.reason());
    }

    @Test
    void rejectsIncompleteCoupleMessages() {
        assertEquals(Optional.of(new EventRejectedMessage(null, "SEND_COUPLE_MESSAGE", "game id is missing")),
                handler.handle(new SendCoupleMessageMessage(null, "p1", "hi")));
        assertEquals(Optional.of(new EventRejectedMessage("g1", "SEND_COUPLE_MESSAGE", "player id is missing")),
                handler.handle(new SendCoupleMessageMessage("g1", " ", "hi")));
        assertEquals(Optional.of(new EventRejectedMessage("g1", "SEND_COUPLE_MESSAGE", "text is missing")),
                handler.handle(new SendCoupleMessageMessage("g1", "p1", null)));
        assertEquals(Optional.of(new EventRejectedMessage("nope", "SEND_COUPLE_MESSAGE", "unknown game: nope")),
                handler.handle(new SendCoupleMessageMessage("nope", "p1", "hi")));
    }
}
