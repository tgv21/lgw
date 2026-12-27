package com.lgw.core.protocol;

/**
 * {@code MAYOR_NAMED}: the dead mayor {@code previousId} made {@code playerId} the new mayor, or, if {@code random},
 * did not in time: {@code playerId} was drawn at random.
 */
public record MayorNamedMessage(String gameId, String previousId, String playerId, boolean random) implements OutgoingMessage {
}
