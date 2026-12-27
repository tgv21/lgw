package com.lgw.core.protocol;

/**
 * {@code REMOVE_CORPSE}: the corpse of {@code playerId} was reported and is taken away.
 */
public record RemoveCorpseMessage(String gameId, String playerId) implements IncomingMessage {
}
