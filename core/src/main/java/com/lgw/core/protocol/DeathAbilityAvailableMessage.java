package com.lgw.core.protocol;

/**
 * {@code DEATH_ABILITY_AVAILABLE}: a player who just died may still use an ability (e.g. the hunter may
 * {@code SHOOT}). For that player only.
 *
 * @param gameId the game
 * @param playerId the dead player
 * @param ability name of the ability they may use
 */
public record DeathAbilityAvailableMessage(String gameId, String playerId, String ability) implements OutgoingMessage {
}
