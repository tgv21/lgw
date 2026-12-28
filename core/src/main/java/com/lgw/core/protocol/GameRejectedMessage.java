package com.lgw.core.protocol;

/**
 * {@code GAME_REJECTED}: the configuration is illegal; no game was started.
 *
 * @param gameId the requested game id (may be {@code null} if it was missing)
 * @param reason why the configuration was refused
 */
public record GameRejectedMessage(String gameId, String reason) implements OutgoingMessage {
}
