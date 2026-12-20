package com.lgw.core.protocol;

import java.util.List;

/**
 * {@code CORE_SHUTDOWN}: the core is stopping. Last message of the connection: the core closes it
 * right after. Every game still running was interrupted without a winner.
 *
 * @param reason           why the core stops
 * @param interruptedGames ids of the games stopped without a winner
 */
public record CoreShutdownMessage(String reason, List<String> interruptedGames) implements OutgoingMessage {

    public CoreShutdownMessage {
        interruptedGames = List.copyOf(interruptedGames);
    }
}
