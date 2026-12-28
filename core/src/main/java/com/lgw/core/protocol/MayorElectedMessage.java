package com.lgw.core.protocol;

import java.util.Map;

/**
 * {@code MAYOR_ELECTED}: end of the election of day 1. {@code playerId} is the mayor, {@code null} if nobody voted;
 * {@code votes} the number of votes for each player who got at least one.
 */
public record MayorElectedMessage(String gameId, Map<String, Integer> votes, String playerId) implements OutgoingMessage {
}
