package com.lgw.core.application;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.GameResult;
import com.lgw.core.game.GameStart;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.protocol.EventRejectedMessage;
import com.lgw.core.protocol.GameCreatedMessage;
import com.lgw.core.protocol.GameEndedMessage;
import com.lgw.core.protocol.PlayerKilledMessage;
import com.lgw.core.protocol.PlayerMovedMessage;
import com.lgw.core.session.GameListener;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Reports what happens in the games to the backend, as protocol messages.
 */
public final class BackendNotifier implements GameListener {

    private final MessageSender sender;

    public BackendNotifier(MessageSender sender) {
        this.sender = Objects.requireNonNull(sender, "sender");
    }

    @Override
    public void onGameStarted(GameStart start) {
        Map<String, String> teams = new LinkedHashMap<>();
        start.assignments().forEach((player, team) -> teams.put(player.value(), team.name()));
        Map<String, String> positions = new LinkedHashMap<>();
        start.positions().forEach((player, place) -> positions.put(player.value(), place));
        sender.send(new GameCreatedMessage(start.gameId().value(), start.mapName(), teams, positions));
    }

    @Override
    public void onEventAccepted(GameId gameId, GameEvent event, List<GameUpdate> updates) {
        for (GameUpdate update : updates) {
            sender.send(switch (update) {
                case GameUpdate.PlayerKilled killed -> new PlayerKilledMessage(gameId.value(), killed.player().value());
                case GameUpdate.PlayerMoved moved ->
                        new PlayerMovedMessage(gameId.value(), moved.player().value(), moved.from(), moved.to());
            });
        }
    }

    @Override
    public void onEventRejected(GameId gameId, GameEvent event, String reason) {
        sender.send(new EventRejectedMessage(gameId.value(), EventTypes.of(event), reason));
    }

    @Override
    public void onGameEnded(GameResult result) {
        sender.send(new GameEndedMessage(
                result.gameId().value(),
                result.winningTeam().name(),
                result.winners().stream().map(PlayerId::value).toList()));
    }
}
