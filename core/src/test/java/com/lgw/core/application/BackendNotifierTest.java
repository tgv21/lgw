package com.lgw.core.application;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.GameResult;
import com.lgw.core.game.GameStart;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.protocol.EventRejectedMessage;
import com.lgw.core.protocol.GameCreatedMessage;
import com.lgw.core.protocol.GameEndedMessage;
import com.lgw.core.protocol.OutgoingMessage;
import com.lgw.core.protocol.PlayerKilledMessage;
import com.lgw.core.protocol.PlayerMovedMessage;
import org.junit.jupiter.api.Test;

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
    void reportsTheCreationWithTheTeamsAndPositions() {
        Map<PlayerId, Team> assignments = new LinkedHashMap<>();
        assignments.put(PlayerId.of("p1"), Team.WEREWOLF);
        assignments.put(PlayerId.of("p2"), Team.VILLAGER);
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        positions.put(PlayerId.of("p1"), "church");
        positions.put(PlayerId.of("p2"), "farm");

        notifier.onGameStarted(new GameStart(GAME_ID, "village", assignments, positions));

        Map<String, String> expectedTeams = new LinkedHashMap<>();
        expectedTeams.put("p1", "WEREWOLF");
        expectedTeams.put("p2", "VILLAGER");
        Map<String, String> expectedPositions = new LinkedHashMap<>();
        expectedPositions.put("p1", "church");
        expectedPositions.put("p2", "farm");
        assertEquals(List.of(new GameCreatedMessage("g1", "village", expectedTeams, expectedPositions)), sent);
        GameCreatedMessage created = (GameCreatedMessage) sent.getFirst();
        assertEquals(List.of("p1", "p2"), List.copyOf(created.assignments().keySet()));
        assertEquals(List.of("p1", "p2"), List.copyOf(created.positions().keySet()));
    }

    @Test
    void reportsAKill() {
        PlayerId p2 = PlayerId.of("p2");
        notifier.onEventAccepted(GAME_ID, new KillPlayerEvent(p2), List.of(new GameUpdate.PlayerKilled(p2)));

        assertEquals(List.of(new PlayerKilledMessage("g1", "p2")), sent);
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
                List.of(new GameUpdate.PlayerMoved(p1, "farm", "mill"), new GameUpdate.PlayerKilled(p1)));

        assertEquals(List.of(new PlayerMovedMessage("g1", "p1", "farm", "mill"), new PlayerKilledMessage("g1", "p1")),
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
