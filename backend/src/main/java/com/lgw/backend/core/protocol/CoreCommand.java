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
        @JsonSubTypes.Type(value = CoreCommand.ListMaps.class, name = "LIST_MAPS"),
        @JsonSubTypes.Type(value = CoreCommand.GetMap.class, name = "GET_MAP")
})
public sealed interface CoreCommand {

    /**
     * {@code CREATE_GAME}: sends a game configuration; the core validates it and, if legal, starts the game.
     * Answered by {@link CoreEvent.GameCreated} or {@link CoreEvent.GameRejected}.
     *
     * @param gameId  unique id of the game
     * @param map     name of the map set to play on
     * @param players unique ids of the players
     * @param teams   number of players per team name, e.g. {@code {"VILLAGER": 3, "WEREWOLF": 2}}
     */
    record CreateGame(String gameId, String map, List<String> players, Map<String, Integer> teams)
            implements CoreCommand {
    }

    /**
     * {@code KILL_PLAYER}: asks the referee of a game to eliminate a player.
     * Answered by {@link CoreEvent.PlayerKilled} or {@link CoreEvent.EventRejected}.
     */
    record KillPlayer(String gameId, String target) implements CoreCommand {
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
}
