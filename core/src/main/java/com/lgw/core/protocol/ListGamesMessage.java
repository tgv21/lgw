package com.lgw.core.protocol;

/**
 * {@code LIST_GAMES}: asks which games are running, e.g. after a reconnection. Answered by {@code GAME_LIST}.
 */
public record ListGamesMessage() implements IncomingMessage {
}
