package com.lgw.core.protocol;

/**
 * {@code NAME_SUCCESSOR}: the dead mayor, once their corpse is gone, makes {@code target} the new mayor.
 */
public record NameSuccessorMessage(String gameId, String playerId, String target) implements IncomingMessage {
}
