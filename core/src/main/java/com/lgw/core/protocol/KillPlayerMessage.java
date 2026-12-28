package com.lgw.core.protocol;

/**
 * {@code KILL_PLAYER}: administration command eliminating a player, whatever the phase or the place.
 * Players kill through their abilities ({@code USE_ABILITY}).
 *
 * @param gameId the game
 * @param target the player to eliminate
 */
public record KillPlayerMessage(String gameId, String target) implements IncomingMessage {
}
