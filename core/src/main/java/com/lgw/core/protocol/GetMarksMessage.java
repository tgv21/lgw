package com.lgw.core.protocol;

/**
 * {@code GET_MARKS}: asks for the current marks of the werewolves in a game. Answered by {@code MARKS}
 * once every message sent before it for this game has been handled, or by {@code QUERY_REJECTED}.
 *
 * @param gameId the game
 */
public record GetMarksMessage(String gameId) implements IncomingMessage {
}
