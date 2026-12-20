package com.lgw.core.application;

import com.lgw.core.config.GameConfiguration;
import com.lgw.core.config.InvalidConfigurationException;
import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.protocol.CreateGameMessage;
import com.lgw.core.protocol.EventRejectedMessage;
import com.lgw.core.protocol.GameRejectedMessage;
import com.lgw.core.protocol.GetMapMessage;
import com.lgw.core.protocol.IncomingMessage;
import com.lgw.core.protocol.KillPlayerMessage;
import com.lgw.core.protocol.ListMapsMessage;
import com.lgw.core.protocol.MapNotFoundMessage;
import com.lgw.core.protocol.MovePlayerMessage;
import com.lgw.core.protocol.OutgoingMessage;
import com.lgw.core.session.GameManager;
import com.lgw.core.session.UnknownGameException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Translates backend messages into engine calls.
 *
 * <p>Returns the immediate reply to map queries, and when a request is refused before reaching a game. Everything that
 * happens inside a game (creation, accepted/refused events, end) is reported asynchronously through
 * the {@link com.lgw.core.session.GameListener}.
 */
public final class CommandHandler {

    private final GameManager gameManager;
    private final MapCatalog maps;

    public CommandHandler(GameManager gameManager, MapCatalog maps) {
        this.gameManager = Objects.requireNonNull(gameManager, "gameManager");
        this.maps = Objects.requireNonNull(maps, "maps");
    }

    /**
     * @return the reply to send right away, if any
     */
    public Optional<OutgoingMessage> handle(IncomingMessage message) {
        Objects.requireNonNull(message, "message");
        return switch (message) {
            case CreateGameMessage create -> createGame(create);
            case KillPlayerMessage kill -> killPlayer(kill);
            case MovePlayerMessage move -> movePlayer(move);
            case ListMapsMessage ignored -> Optional.of(MapViews.list(maps));
            case GetMapMessage get -> getMap(get);
        };
    }

    private Optional<OutgoingMessage> getMap(GetMapMessage message) {
        if (isBlank(message.map())) {
            return Optional.of(new MapNotFoundMessage(message.map(), "map is missing"));
        }
        return Optional.of(maps.find(message.map())
                .<OutgoingMessage>map(MapViews::details)
                .orElseGet(() -> new MapNotFoundMessage(message.map(), "unknown map: " + message.map())));
    }

    private Optional<OutgoingMessage> movePlayer(MovePlayerMessage message) {
        String type = EventTypes.MOVE_PLAYER;
        if (isBlank(message.gameId())) {
            return rejectEvent(message.gameId(), type, "game id is missing");
        }
        if (isBlank(message.playerId())) {
            return rejectEvent(message.gameId(), type, "player id is missing");
        }
        if (isBlank(message.destination())) {
            return rejectEvent(message.gameId(), type, "destination is missing");
        }
        MovePlayerEvent event = new MovePlayerEvent(PlayerId.of(message.playerId()), message.destination());
        return submit(message.gameId(), type, event);
    }

    private Optional<OutgoingMessage> submit(String gameId, String type, GameEvent event) {
        try {
            gameManager.submitEvent(GameId.of(gameId), event);
            return Optional.empty();
        } catch (UnknownGameException e) {
            return rejectEvent(gameId, type, e.getMessage());
        }
    }

    private Optional<OutgoingMessage> createGame(CreateGameMessage message) {
        try {
            gameManager.createGame(toConfiguration(message));
            return Optional.empty();
        } catch (InvalidConfigurationException e) {
            return Optional.of(new GameRejectedMessage(message.gameId(), e.getMessage()));
        }
    }

    private Optional<OutgoingMessage> killPlayer(KillPlayerMessage message) {
        String type = EventTypes.KILL_PLAYER;
        if (isBlank(message.gameId())) {
            return rejectEvent(message.gameId(), type, "game id is missing");
        }
        if (isBlank(message.target())) {
            return rejectEvent(message.gameId(), type, "target is missing");
        }
        return submit(message.gameId(), type, new KillPlayerEvent(PlayerId.of(message.target())));
    }

    private static Optional<OutgoingMessage> rejectEvent(String gameId, String type, String reason) {
        return Optional.of(new EventRejectedMessage(gameId, type, reason));
    }

    /**
     * Maps the raw message to a configuration. Only protocol-level problems (missing id, unknown team
     * name...) are reported here; game rules are checked by the validator.
     */
    private static GameConfiguration toConfiguration(CreateGameMessage message) throws InvalidConfigurationException {
        if (isBlank(message.gameId())) {
            throw new InvalidConfigurationException("game id is missing");
        }
        return new GameConfiguration(GameId.of(message.gameId()), message.map(), toPlayers(message.players()),
                toTeams(message.teams()));
    }

    private static List<PlayerId> toPlayers(List<String> rawPlayers) throws InvalidConfigurationException {
        if (rawPlayers == null) {
            return null;
        }
        List<PlayerId> players = new ArrayList<>(rawPlayers.size());
        for (String raw : rawPlayers) {
            if (raw == null) {
                players.add(null);
            } else if (raw.isBlank()) {
                throw new InvalidConfigurationException("player id must not be blank");
            } else {
                players.add(PlayerId.of(raw));
            }
        }
        return players;
    }

    private static Map<Team, Integer> toTeams(Map<String, Integer> rawTeams) throws InvalidConfigurationException {
        if (rawTeams == null) {
            return null;
        }
        Map<Team, Integer> teams = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : rawTeams.entrySet()) {
            String name = entry.getKey();
            Team team = Team.fromName(name)
                    .orElseThrow(() -> new InvalidConfigurationException("unknown team: " + name));
            teams.put(team, entry.getValue());
        }
        return teams;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
