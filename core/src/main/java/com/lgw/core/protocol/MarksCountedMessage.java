package com.lgw.core.protocol;

/**
 * {@code MARKS_COUNTED}: at the end of a night, how many werewolves marked a player ({@code SENSE_MARKS}).
 * For that player only.
 *
 * @param gameId the game
 * @param playerId the player
 * @param marks number of living werewolves who marked them
 */
public record MarksCountedMessage(String gameId, String playerId, int marks) implements OutgoingMessage {
}
