package com.lgw.core.application;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.GameResult;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.protocol.EventRejectedMessage;
import com.lgw.core.protocol.GameCreatedMessage;
import com.lgw.core.protocol.GameEndedMessage;
import com.lgw.core.protocol.OutgoingMessage;
import com.lgw.core.protocol.PlayerKilledMessage;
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
    void reportsTheCreationWithTheTeams() {
        Map<PlayerId, Team> assignments = new LinkedHashMap<>();
        assignments.put(PlayerId.of("p1"), Team.WEREWOLF);
        assignments.put(PlayerId.of("p2"), Team.VILLAGER);

        notifier.onGameStarted(GAME_ID, assignments);

        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("p1", "WEREWOLF");
        expected.put("p2", "VILLAGER");
        assertEquals(List.of(new GameCreatedMessage("g1", expected)), sent);
        assertEquals(List.of("p1", "p2"), List.copyOf(((GameCreatedMessage) sent.getFirst()).assignments().keySet()));
    }

    @Test
    void reportsAKill() {
        notifier.onEventAccepted(GAME_ID, new KillPlayerEvent(PlayerId.of("p2")));

        assertEquals(List.of(new PlayerKilledMessage("g1", "p2")), sent);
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
