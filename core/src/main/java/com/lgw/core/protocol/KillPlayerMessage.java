package com.lgw.core.protocol;

/**
 * {@code KILL_PLAYER}: event asking the referee of a game to eliminate a player.
 *
 * @param gameId the game
 * @param target the player to eliminate
 */
public record KillPlayerMessage(String gameId, String target) implements IncomingMessage {
}
