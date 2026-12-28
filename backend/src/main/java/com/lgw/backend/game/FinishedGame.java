package com.lgw.backend.game;

import java.time.Instant;
import java.util.List;

/**
 * What is worth keeping of a game that ended, to balance the roles. Says nothing of who played: no id, no name.
 *
 * @param days            the day the game ended
 * @param lastPhase       the phase it ended in
 * @param phaseSeconds    duration of a day and of a night; {@code null} if the core did not say
 * @param cooldownSeconds minimum time between two moves of a player
 * @param randomCouple    whether two players were lovers from the start, without a cupid
 * @param winningTeam     the team that won ({@code VILLAGER}, {@code WEREWOLF}, {@code SOLO}, {@code COUPLE}), or
 *                        {@code null} if nobody did
 */
public record FinishedGame(String id, String map, Instant startedAt, Instant endedAt, int days, Phase lastPhase,
                           Long phaseSeconds, long cooldownSeconds, boolean randomCouple, String winningTeam,
                           List<Player> players) {

    /**
     * @param role       role at the start of the game
     * @param startTeam  team of that role
     * @param finalTeam  team at the end: another one after an infection, or in a couple
     * @param won        whether they are among the winners
     * @param deathCause why they died; {@code null} if they survived, or if the core did not say
     */
    public record Player(String role, String startTeam, String finalTeam, boolean survived, boolean won,
                         String deathCause) {
    }
}
