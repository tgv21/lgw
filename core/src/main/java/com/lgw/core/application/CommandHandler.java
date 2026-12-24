package com.lgw.core.application;

import com.lgw.core.config.GameConfiguration;
import com.lgw.core.config.InvalidConfigurationException;
import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.SendCoupleMessageEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.protocol.CreateGameMessage;
import com.lgw.core.protocol.EventRejectedMessage;
import com.lgw.core.protocol.GameRejectedMessage;
import com.lgw.core.protocol.GetMarksMessage;
import com.lgw.core.protocol.GetMapMessage;
import com.lgw.core.protocol.IncomingMessage;
import com.lgw.core.protocol.KillPlayerMessage;
import com.lgw.core.protocol.ListMapsMessage;
import com.lgw.core.protocol.ListRolesMessage;
import com.lgw.core.protocol.MapNotFoundMessage;
import com.lgw.core.protocol.MovePlayerMessage;
import com.lgw.core.protocol.OutgoingMessage;
import com.lgw.core.protocol.QueryRejectedMessage;
import com.lgw.core.protocol.SendCoupleMessageMessage;
import com.lgw.core.protocol.UseAbilityMessage;
import com.lgw.core.role.Ability;
import com.lgw.core.role.RoleCatalog;
import com.lgw.core.session.GameManager;
import com.lgw.core.session.UnknownGameException;

import java.util.ArrayList;
import java.util.List;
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

    static final String GET_MARKS = "GET_MARKS";

    private final GameManager gameManager;
    private final MapCatalog maps;
    private final RoleCatalog roles;

    public CommandHandler(GameManager gameManager, MapCatalog maps, RoleCatalog roles) {
        this.gameManager = Objects.requireNonNull(gameManager, "gameManager");
        this.maps = Objects.requireNonNull(maps, "maps");
        this.roles = Objects.requireNonNull(roles, "roles");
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
            case UseAbilityMessage use -> useAbility(use);
            case ListRolesMessage ignored -> Optional.of(RoleViews.list(roles));
            case GetMarksMessage get -> getMarks(get);
            case SendCoupleMessageMessage send -> sendCoupleMessage(send);
        };
    }

    private Optional<OutgoingMessage> sendCoupleMessage(SendCoupleMessageMessage message) {
        String type = EventTypes.SEND_COUPLE_MESSAGE;
        if (isBlank(message.gameId())) {
            return rejectEvent(message.gameId(), type, "game id is missing");
        }
        if (isBlank(message.playerId())) {
            return rejectEvent(message.gameId(), type, "player id is missing");
        }
        if (message.text() == null) {
            return rejectEvent(message.gameId(), type, "text is missing");
        }
        return submit(message.gameId(), type,
                new SendCoupleMessageEvent(PlayerId.of(message.playerId()), message.text()));
    }

    private Optional<OutgoingMessage> useAbility(UseAbilityMessage message) {
        String type = EventTypes.USE_ABILITY;
        if (isBlank(message.gameId())) {
            return rejectEvent(message.gameId(), type, "game id is missing");
        }
        if (isBlank(message.playerId())) {
            return rejectEvent(message.gameId(), type, "player id is missing");
        }
        if (isBlank(message.ability())) {
            return rejectEvent(message.gameId(), type, "ability is missing");
        }
        Optional<Ability> ability = Ability.fromName(message.ability());
        if (ability.isEmpty()) {
            return rejectEvent(message.gameId(), type, "unknown ability: " + message.ability());
        }
        PlayerId target = isBlank(message.target()) ? null : PlayerId.of(message.target());
        PlayerId secondTarget = isBlank(message.secondTarget()) ? null : PlayerId.of(message.secondTarget());
        String role = isBlank(message.role()) ? null : message.role();
        return submit(message.gameId(), type,
                new UseAbilityEvent(PlayerId.of(message.playerId()), ability.get(), target, secondTarget, role));
    }

    private Optional<OutgoingMessage> getMarks(GetMarksMessage message) {
        if (isBlank(message.gameId())) {
            return Optional.of(new QueryRejectedMessage(message.gameId(), GET_MARKS, "game id is missing"));
        }
        try {
            gameManager.requestMarks(GameId.of(message.gameId()));
            return Optional.empty();
        } catch (UnknownGameException e) {
            return Optional.of(new QueryRejectedMessage(message.gameId(), GET_MARKS, e.getMessage()));
        }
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
     * Maps the raw message to a configuration. Only protocol-level problems (missing or blank id) are
     * reported here; game rules (roles, map...) are checked by the validator.
     */
    private static GameConfiguration toConfiguration(CreateGameMessage message) throws InvalidConfigurationException {
        if (isBlank(message.gameId())) {
            throw new InvalidConfigurationException("game id is missing");
        }
        return new GameConfiguration(GameId.of(message.gameId()), message.map(), toPlayers(message.players()),
                message.roles(), message.phaseDurationSeconds());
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

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
