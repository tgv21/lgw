package com.lgw.core.session;

import com.lgw.core.domain.GameId;

import java.util.List;

/**
 * What {@link GameManager#shutdown} did.
 *
 * @param interruptedGames games stopped without a winner, sorted by id
 * @param allTerminated    whether every game thread exited within the timeout
 */
public record ShutdownReport(List<GameId> interruptedGames, boolean allTerminated) {

    public ShutdownReport {
        interruptedGames = List.copyOf(interruptedGames);
    }
}
