package com.lgw.core.protocol;

/**
 * {@code INFECTION_ARMED}: the infect father armed the infection of the night. For the infect father only.
 *
 * @param gameId the game
 * @param playerId the infect father
 */
public record InfectionArmedMessage(String gameId, String playerId) implements OutgoingMessage {
}
