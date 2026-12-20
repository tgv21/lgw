package com.lgw.core.application;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.GameResult;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.protocol.EventRejectedMessage;
import com.lgw.core.protocol.GameCreatedMessage;
import com.lgw.core.protocol.GameEndedMessage;
import com.lgw.core.protocol.PlayerKilledMessage;
import com.lgw.core.session.GameListener;

import java.util.LinkedHashMap;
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
    public void onGameStarted(GameId gameId, Map<PlayerId, Team> assignments) {
        Map<String, String> raw = new LinkedHashMap<>();
        assignments.forEach((player, team) -> raw.put(player.value(), team.name()));
        sender.send(new GameCreatedMessage(gameId.value(), raw));
    }

    @Override
    public void onEventAccepted(GameId gameId, GameEvent event) {
        switch (event) {
            case KillPlayerEvent kill -> sender.send(new PlayerKilledMessage(gameId.value(), kill.target().value()));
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
