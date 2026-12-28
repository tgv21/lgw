package com.lgw.core.protocol;

/**
 * {@code PLACES_ENLARGED}: every place of the map can hold one more player. For every player.
 *
 * @param gameId        the game
 * @param extraCapacity how many seats every place gained since the start, on top of the capacities of the map
 */
public record PlacesEnlargedMessage(String gameId, int extraCapacity)
        implements OutgoingMessage {
}
