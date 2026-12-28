package com.lgw.core.protocol;

/**
 * {@code BEAR_GROWLED}: when a day starts, the number of werewolves around a bear tamer ({@code GROWL}).
 * For every player.
 *
 * @param gameId the game
 * @param playerId the bear tamer
 * @param place where the bear tamer stands
 * @param werewolves number of living werewolves on that place (whoever marks, the tamer included if infected)
 */
public record BearGrowledMessage(String gameId, String playerId, String place, int werewolves)
        implements OutgoingMessage {
}
