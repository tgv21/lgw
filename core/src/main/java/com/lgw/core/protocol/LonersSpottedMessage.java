package com.lgw.core.protocol;

import java.util.List;

/**
 * {@code LONERS_SPOTTED}: the places where exactly one living player stands, at the time of the
 * request. For the player who used {@code SPOT_LONERS} only.
 *
 * @param gameId   the game
 * @param playerId the player who asked
 * @param places   the places, in map order
 */
public record LonersSpottedMessage(String gameId, String playerId, List<String> places) implements OutgoingMessage {

    public LonersSpottedMessage {
        places = List.copyOf(places);
    }
}
