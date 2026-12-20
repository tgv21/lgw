package com.lgw.core.protocol;

import java.util.List;

/**
 * {@code GAME_ENDED}: only one team is left; the game thread is gone.
 *
 * @param gameId      the game
 * @param winningTeam name of the last team standing
 * @param winners     every player of the winning team, dead or alive
 */
public record GameEndedMessage(String gameId, String winningTeam, List<String> winners) implements OutgoingMessage {
}
