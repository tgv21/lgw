package com.lgw.backend.core.protocol;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.util.List;
import java.util.Map;

/**
 * A message the core sends to the backend. Mirrors {@code OutgoingMessage} of the core
 * (see {@code core/README.md}, "Core → backend").
 *
 * <p>Messages of a given game always arrive in order ({@code GAME_CREATED} first, {@code GAME_ENDED} last);
 * messages of different games may interleave.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = CoreEvent.GameCreated.class, name = "GAME_CREATED"),
        @JsonSubTypes.Type(value = CoreEvent.GameRejected.class, name = "GAME_REJECTED"),
        @JsonSubTypes.Type(value = CoreEvent.PlayerKilled.class, name = "PLAYER_KILLED"),
        @JsonSubTypes.Type(value = CoreEvent.EventRejected.class, name = "EVENT_REJECTED"),
        @JsonSubTypes.Type(value = CoreEvent.GameEnded.class, name = "GAME_ENDED"),
        @JsonSubTypes.Type(value = CoreEvent.Error.class, name = "ERROR"),
        @JsonSubTypes.Type(value = CoreEvent.CoreShutdown.class, name = "CORE_SHUTDOWN")
})
public sealed interface CoreEvent {

    /** Protocol name of the {@code KILL_PLAYER} event, as found in {@link EventRejected#eventType()}. */
    String KILL_PLAYER = "KILL_PLAYER";

    /**
     * {@code GAME_CREATED}: the game is running.
     *
     * @param assignments team name of each player id
     */
    record GameCreated(String gameId, Map<String, String> assignments) implements CoreEvent {
    }

    /**
     * {@code GAME_REJECTED}: the configuration is illegal; no game was started.
     *
     * @param gameId the requested game id ({@code null} if it was missing)
     */
    record GameRejected(String gameId, String reason) implements CoreEvent {
    }

    /** {@code PLAYER_KILLED}: the referee accepted a kill; the player is dead. */
    record PlayerKilled(String gameId, String playerId) implements CoreEvent {
    }

    /**
     * {@code EVENT_REJECTED}: the referee refused an event; the game state is unchanged.
     *
     * @param eventType type of the refused event, e.g. {@code KILL_PLAYER}
     */
    record EventRejected(String gameId, String eventType, String reason) implements CoreEvent {
    }

    /**
     * {@code GAME_ENDED}: only one team is left; the game is over and forgotten by the core.
     *
     * @param winners every player of the winning team, dead or alive
     */
    record GameEnded(String gameId, String winningTeam, List<String> winners) implements CoreEvent {
    }

    /** {@code ERROR}: the core could not understand a message, or refused the connection. */
    record Error(String reason) implements CoreEvent {
    }

    /**
     * {@code CORE_SHUTDOWN}: the core is stopping; last message before it closes the connection.
     *
     * @param interruptedGames games stopped without a winner
     */
    record CoreShutdown(String reason, List<String> interruptedGames) implements CoreEvent {
    }
}
