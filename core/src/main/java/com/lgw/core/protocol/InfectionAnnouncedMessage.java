package com.lgw.core.protocol;

/**
 * {@code INFECTION_ANNOUNCED}: someone was infected this night, without saying who. For every player.
 *
 * @param gameId the game
 */
public record InfectionAnnouncedMessage(String gameId) implements OutgoingMessage {
}
