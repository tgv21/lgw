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
        @JsonSubTypes.Type(value = CoreCommand.KillPlayer.class, name = "KILL_PLAYER")
})
public sealed interface CoreCommand {

    /** The id of the game the command is about. */
    String gameId();

    /**
     * {@code CREATE_GAME}: sends a game configuration; the core validates it and, if legal, starts the game.
     * Answered by {@link CoreEvent.GameCreated} or {@link CoreEvent.GameRejected}.
     *
     * @param gameId  unique id of the game
     * @param players unique ids of the players
     * @param teams   number of players per team name, e.g. {@code {"VILLAGER": 3, "WEREWOLF": 2}}
     */
    record CreateGame(String gameId, List<String> players, Map<String, Integer> teams) implements CoreCommand {
    }

    /**
     * {@code KILL_PLAYER}: asks the referee of a game to eliminate a player.
     * Answered by {@link CoreEvent.PlayerKilled} or {@link CoreEvent.EventRejected}.
     *
     * @param gameId the game
     * @param target the player to eliminate
     */
    record KillPlayer(String gameId, String target) implements CoreCommand {
    }
}
