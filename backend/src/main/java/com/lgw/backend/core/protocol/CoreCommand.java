package com.lgw.backend.core.protocol;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.util.List;
import java.util.Map;

/**
 * A message the backend sends to the core. Mirrors {@code IncomingMessage} of the core
 * (see {@code core/README.md}, "Backend → core").
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = CoreCommand.CreateGame.class, name = "CREATE_GAME"),
        @JsonSubTypes.Type(value = CoreCommand.KillPlayer.class, name = "KILL_PLAYER"),
        @JsonSubTypes.Type(value = CoreCommand.MovePlayer.class, name = "MOVE_PLAYER"),
        @JsonSubTypes.Type(value = CoreCommand.UseAbility.class, name = "USE_ABILITY"),
        @JsonSubTypes.Type(value = CoreCommand.ListMaps.class, name = "LIST_MAPS"),
        @JsonSubTypes.Type(value = CoreCommand.GetMap.class, name = "GET_MAP"),
        @JsonSubTypes.Type(value = CoreCommand.ListRoles.class, name = "LIST_ROLES"),
        @JsonSubTypes.Type(value = CoreCommand.GetMarks.class, name = "GET_MARKS")
})
public sealed interface CoreCommand {

    /**
     * {@code CREATE_GAME}: sends a game configuration; the core validates it and, if legal, starts the game.
     * Answered by {@link CoreEvent.GameCreated} or {@link CoreEvent.GameRejected}.
     *
     * @param gameId               unique id of the game
     * @param map                  name of the map set to play on
     * @param players              unique ids of the players
     * @param roles                number of players per role name, e.g. {@code {"villager": 3, "werewolf": 2}}
     * @param phaseDurationSeconds duration of a day and of a night, in seconds (strictly positive)
     */
    record CreateGame(String gameId, String map, List<String> players, Map<String, Integer> roles,
                      int phaseDurationSeconds) implements CoreCommand {
    }

    /**
     * {@code KILL_PLAYER}: administration command, the referee eliminates a player whatever the phase.
     * Answered by {@link CoreEvent.PlayerKilled} (without killer) or {@link CoreEvent.EventRejected}.
     */
    record KillPlayer(String gameId, String target) implements CoreCommand {
    }

    /**
     * {@code USE_ABILITY}: a player uses an ability of their role, e.g. {@code MARK} or {@code VOTE}.
     * Answered by the outcome ({@link CoreEvent.PlayerMarked} for {@code MARK}, {@link CoreEvent.VoteCast} for
     * {@code VOTE}) or {@link CoreEvent.EventRejected}.
     *
     * @param target targeted player, if the ability needs one
     */
    record UseAbility(String gameId, String playerId, String ability, String target) implements CoreCommand {
    }

    /**
     * {@code MOVE_PLAYER}: a player moves to an adjacent place.
     * Answered by {@link CoreEvent.PlayerMoved} or {@link CoreEvent.EventRejected}.
     */
    record MovePlayer(String gameId, String playerId, String destination) implements CoreCommand {
    }

    /** {@code LIST_MAPS}: asks for the map sets. Answered by {@link CoreEvent.MapList}. */
    record ListMaps() implements CoreCommand {
    }

    /**
     * {@code GET_MAP}: asks for the full description of a map set.
     * Answered by {@link CoreEvent.MapDetails} or {@link CoreEvent.MapNotFound}.
     */
    record GetMap(String map) implements CoreCommand {
    }

    /** {@code LIST_ROLES}: asks for the roles the core knows. Answered by {@link CoreEvent.RoleList}. */
    record ListRoles() implements CoreCommand {
    }

    /**
     * {@code GET_MARKS}: asks for the current marks of the werewolves in a game. The core answers once every
     * message sent before it for this game is handled, by {@link CoreEvent.Marks} or
     * {@link CoreEvent.QueryRejected}.
     */
    record GetMarks(String gameId) implements CoreCommand {
    }
}
