package com.lgw.core.protocol;

import java.util.List;

/**
 * {@code GAME_ENDED}: only one side is left; the game thread is gone.
 *
 * @param gameId      the game
 * @param winningTeam name of the last team standing ({@code SOLO} when a solo player won alone)
 * @param winners     every player of the winning team, dead or alive; only the winner for {@code SOLO}
 */
public record GameEndedMessage(String gameId, String winningTeam, List<String> winners) implements OutgoingMessage {
}
