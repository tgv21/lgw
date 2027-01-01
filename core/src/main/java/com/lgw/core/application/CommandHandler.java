package com.lgw.core.application;

import com.lgw.core.config.GameConfiguration;
import com.lgw.core.config.InvalidConfigurationException;
import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.BreakTieEvent;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.NameSuccessorEvent;
import com.lgw.core.game.event.RemoveCorpseEvent;
import com.lgw.core.game.event.SendCoupleMessageEvent;
import com.lgw.core.game.event.SkipPhaseEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.protocol.BreakTieMessage;
import com.lgw.core.protocol.CreateGameMessage;
import com.lgw.core.protocol.EventRejectedMessage;
import com.lgw.core.protocol.GameListMessage;
import com.lgw.core.protocol.GameRejectedMessage;
import com.lgw.core.protocol.GetMarksMessage;
import com.lgw.core.protocol.GetMapMessage;
import com.lgw.core.protocol.IncomingMessage;
import com.lgw.core.protocol.KillPlayerMessage;
import com.lgw.core.protocol.ListGamesMessage;
import com.lgw.core.protocol.ListMapsMessage;
import com.lgw.core.protocol.ListRolesMessage;
import com.lgw.core.protocol.MapNotFoundMessage;
import com.lgw.core.protocol.MovePlayerMessage;
import com.lgw.core.protocol.NameSuccessorMessage;
import com.lgw.core.protocol.OutgoingMessage;
import com.lgw.core.protocol.QueryRejectedMessage;
import com.lgw.core.protocol.RemoveCorpseMessage;
import com.lgw.core.protocol.SendCoupleMessageMessage;
import com.lgw.core.protocol.SkipPhaseMessage;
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
 * <p>Returns the immediate reply to map, role and game list queries, and when a request is refused before reaching a game. Everything that
 * happens inside a game (creation, accepted/refused events, end) is reported asynchronously through
 * the {@link com.lgw.core.session.GameListener}.
 */
public final class CommandHandler {

    static final String GET_MARKS = "GET_MARKS";

    /** A message that cannot be turned into an event: a field is missing or unknown. */
    private static final class InvalidMessageException extends Exception {

        private static final long serialVersionUID = 1L;

        InvalidMessageException(String reason) {
            super(reason);
        }
    }

    @FunctionalInterface
    private interface EventReader {

        GameEvent read() throws InvalidMessageException;
    }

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
            case ListGamesMessage ignored -> Optional.of(new GameListMessage(
                    gameManager.runningGames().stream().map(GameId::value).toList()));
            case SendCoupleMessageMessage send -> sendCoupleMessage(send);
            case SkipPhaseMessage skip -> skipPhase(skip);
            case BreakTieMessage choice -> submit(choice.gameId(), EventTypes.BREAK_TIE, () -> new BreakTieEvent(
                    requirePlayer(choice.playerId(), "player id"), requirePlayer(choice.target(), "target")));
            case NameSuccessorMessage choice -> submit(choice.gameId(), EventTypes.NAME_SUCCESSOR,
                    () -> new NameSuccessorEvent(requirePlayer(choice.playerId(), "player id"),
                            requirePlayer(choice.target(), "target")));
            case RemoveCorpseMessage removal -> submit(removal.gameId(), EventTypes.REMOVE_CORPSE,
                    () -> new RemoveCorpseEvent(requirePlayer(removal.playerId(), "player id")));
        };
    }

    private Optional<OutgoingMessage> skipPhase(SkipPhaseMessage message) {
        return submit(message.gameId(), EventTypes.SKIP_PHASE, () -> {
            PlayerId player = requirePlayer(message.playerId(), "player id");
            if (message.skip() == null) {
                throw new InvalidMessageException("skip is missing");
            }
            return new SkipPhaseEvent(player, message.skip());
        });
    }

    private Optional<OutgoingMessage> sendCoupleMessage(SendCoupleMessageMessage message) {
        return submit(message.gameId(), EventTypes.SEND_COUPLE_MESSAGE, () -> {
            PlayerId player = requirePlayer(message.playerId(), "player id");
            if (message.text() == null) {
                throw new InvalidMessageException("text is missing");
            }
            return new SendCoupleMessageEvent(player, message.text());
        });
    }


    private Optional<OutgoingMessage> useAbility(UseAbilityMessage message) {
        return submit(message.gameId(), EventTypes.USE_ABILITY, () -> {
            PlayerId user = requirePlayer(message.playerId(), "player id");
            String name = require(message.ability(), "ability");
            Ability ability = Ability.fromName(name)
                    .orElseThrow(() -> new InvalidMessageException("unknown ability: " + name));
            return new UseAbilityEvent(user, ability, optionalPlayer(message.target()),
                    optionalPlayer(message.secondTarget()), isBlank(message.role()) ? null : message.role(),
                    isBlank(message.place()) ? null : message.place());
        });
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
        return submit(message.gameId(), EventTypes.MOVE_PLAYER, () -> new MovePlayerEvent(
                requirePlayer(message.playerId(), "player id"), require(message.destination(), "destination")));
    }


    /**
     * Sends an event to its game.
     *
     * @param event reads the event from the message, once the game id is known to be given
     * @return the rejection if the message is invalid or the game unknown
     */
    private Optional<OutgoingMessage> submit(String gameId, String type, EventReader event) {
        try {
            GameId game = GameId.of(require(gameId, "game id"));
            gameManager.submitEvent(game, event.read());
            return Optional.empty();
        } catch (InvalidMessageException | UnknownGameException e) {
            return Optional.of(new EventRejectedMessage(gameId, type, e.getMessage()));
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
        return submit(message.gameId(), EventTypes.KILL_PLAYER,
                () -> new KillPlayerEvent(requirePlayer(message.target(), "target")));
    }


    /**
     * @param field name of the field, for the reason
     * @return the value, neither missing nor blank
     */
    private static String require(String value, String field) throws InvalidMessageException {
        if (isBlank(value)) {
            throw new InvalidMessageException(field + " is missing");
        }
        return value;
    }

    private static PlayerId requirePlayer(String value, String field) throws InvalidMessageException {
        return PlayerId.of(require(value, field));
    }

    private static PlayerId optionalPlayer(String value) {
        return isBlank(value) ? null : PlayerId.of(value);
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
                message.roles(), message.phaseDurationSeconds(), message.moveCooldownSeconds(),
                Boolean.TRUE.equals(message.randomCouple()));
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
