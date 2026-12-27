package com.lgw.core.protocol;

/**
 * {@code SUCCESSION_OPENED}: the mayor {@code playerId} is dead and their corpse is gone, they may name their successor.
 * within {@code durationSeconds}; it is then drawn at random. For that player only.
 */
public record SuccessionOpenedMessage(String gameId, String playerId, long durationSeconds) implements OutgoingMessage {
}
