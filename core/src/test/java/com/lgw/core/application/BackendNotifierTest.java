package com.lgw.core.application;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.GameResult;
import com.lgw.core.game.GameStart;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.protocol.EventRejectedMessage;
import com.lgw.core.protocol.GameCreatedMessage;
import com.lgw.core.protocol.GameEndedMessage;
import com.lgw.core.protocol.OutgoingMessage;
import com.lgw.core.protocol.PhaseChangedMessage;
import com.lgw.core.protocol.PlayerKilledMessage;
import com.lgw.core.protocol.PlayerMovedMessage;
import com.lgw.core.role.Ability;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BackendNotifierTest {

    private static final GameId GAME_ID = GameId.of("g1");

    private final List<OutgoingMessage> sent = new ArrayList<>();
    private final BackendNotifier notifier = new BackendNotifier(sent::add);

    @Test
    void reportsTheCreationWithRolesTeamsPositionsAndPhase() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(PlayerId.of("p1"), StandardRoles.WEREWOLF);
        roles.put(PlayerId.of("p2"), StandardRoles.VILLAGER);
        Map<PlayerId, Team> teams = new LinkedHashMap<>();
        teams.put(PlayerId.of("p1"), Team.WEREWOLF);
        teams.put(PlayerId.of("p2"), Team.VILLAGER);
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        positions.put(PlayerId.of("p1"), "church");
        positions.put(PlayerId.of("p2"), "farm");

        notifier.onGameStarted(new GameStart(GAME_ID, "village", roles, teams, positions, Phase.DAY, 1,
                Duration.ofSeconds(90)));

        Map<String, String> expectedRoles = new LinkedHashMap<>();
        expectedRoles.put("p1", "werewolf");
        expectedRoles.put("p2", "villager");
        Map<String, String> expectedTeams = new LinkedHashMap<>();
        expectedTeams.put("p1", "WEREWOLF");
        expectedTeams.put("p2", "VILLAGER");
        Map<String, String> expectedPositions = new LinkedHashMap<>();
        expectedPositions.put("p1", "church");
        expectedPositions.put("p2", "farm");
        assertEquals(List.of(new GameCreatedMessage("g1", "village", expectedRoles, expectedTeams, expectedPositions,
                "DAY", 1, 90)), sent);
        GameCreatedMessage created = (GameCreatedMessage) sent.getFirst();
        assertEquals(List.of("p1", "p2"), List.copyOf(created.roles().keySet()));
        assertEquals(List.of("p1", "p2"), List.copyOf(created.teams().keySet()));
        assertEquals(List.of("p1", "p2"), List.copyOf(created.positions().keySet()));
    }

    @Test
    void reportsAKillByAbilityWithItsKiller() {
        PlayerId victim = PlayerId.of("p2");
        PlayerId killer = PlayerId.of("p1");
        notifier.onEventAccepted(GAME_ID, new UseAbilityEvent(killer, Ability.NIGHT_KILL, victim),
                List.of(new GameUpdate.PlayerKilled(victim, killer)));

        assertEquals(List.of(new PlayerKilledMessage("g1", "p2", "p1")), sent);
    }

    @Test
    void reportsAPhaseChange() {
        notifier.onGameUpdated(GAME_ID, List.of(new GameUpdate.PhaseChanged(Phase.NIGHT, 3)));

        assertEquals(List.of(new PhaseChangedMessage("g1", "NIGHT", 3)), sent);
    }

    @Test
    void reportsARejectedAbility() {
        notifier.onEventRejected(GAME_ID, new UseAbilityEvent(PlayerId.of("p1"), Ability.NIGHT_KILL, null),
                "NIGHT_KILL needs a target");

        assertEquals(List.of(new EventRejectedMessage("g1", "USE_ABILITY", "NIGHT_KILL needs a target")), sent);
    }

    @Test
    void reportsAKill() {
        PlayerId p2 = PlayerId.of("p2");
        notifier.onEventAccepted(GAME_ID, new KillPlayerEvent(p2), List.of(new GameUpdate.PlayerKilled(p2, null)));

        assertEquals(List.of(new PlayerKilledMessage("g1", "p2", null)), sent);
    }

    @Test
    void reportsAMove() {
        PlayerId p1 = PlayerId.of("p1");
        notifier.onEventAccepted(GAME_ID, new MovePlayerEvent(p1, "mill"),
                List.of(new GameUpdate.PlayerMoved(p1, "farm", "mill")));

        assertEquals(List.of(new PlayerMovedMessage("g1", "p1", "farm", "mill")), sent);
    }

    @Test
    void reportsEveryUpdateOfAnEventInOrder() {
        PlayerId p1 = PlayerId.of("p1");
        notifier.onEventAccepted(GAME_ID, new MovePlayerEvent(p1, "mill"),
                List.of(new GameUpdate.PlayerMoved(p1, "farm", "mill"), new GameUpdate.PlayerKilled(p1, null)));

        assertEquals(List.of(new PlayerMovedMessage("g1", "p1", "farm", "mill"),
                        new PlayerKilledMessage("g1", "p1", null)),
                sent);
    }

    @Test
    void reportsARejectedMove() {
        notifier.onEventRejected(GAME_ID, new MovePlayerEvent(PlayerId.of("p1"), "mill"), "place mill is full");

        assertEquals(List.of(new EventRejectedMessage("g1", "MOVE_PLAYER", "place mill is full")), sent);
    }

    @Test
    void reportsARejectedEvent() {
        notifier.onEventRejected(GAME_ID, new KillPlayerEvent(PlayerId.of("p2")), "player p2 is already dead");

        assertEquals(List.of(new EventRejectedMessage("g1", "KILL_PLAYER", "player p2 is already dead")), sent);
    }

    @Test
    void reportsTheWinners() {
        notifier.onGameEnded(new GameResult(GAME_ID, Team.VILLAGER, List.of(PlayerId.of("p1"), PlayerId.of("p3"))));

        assertEquals(List.of(new GameEndedMessage("g1", "VILLAGER", List.of("p1", "p3"))), sent);
    }

    @Test
    void requiresASender() {
        assertThrows(NullPointerException.class, () -> new BackendNotifier(null));
    }
}
