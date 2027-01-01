package com.lgw.core.protocol;

/**
 * {@code PLACE_SCATTERED}: a trickster werewolf emptied a place. Sent after the {@code PLAYER_TELEPORTED} of everybody
 * who left it (nobody, if it was empty), for the trickster only, who is not told whom it moved.
 *
 * @param gameId   the game
 * @param playerId the trickster werewolf
 * @param place    the chosen place
 */
public record PlaceScatteredMessage(String gameId, String playerId, String place) implements OutgoingMessage {
}
