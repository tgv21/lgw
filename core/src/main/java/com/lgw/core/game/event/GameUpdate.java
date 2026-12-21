package com.lgw.core.game.event;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A change of the game state, caused by an accepted event or by time (day/night cycle).
 */
public sealed interface GameUpdate {

    /**
     * The player died and left the map.
     *
     * @param player the dead player
     * @param killer the player whose ability killed them, {@code null} when no single player killed them (administration kill, werewolves, vote)
     * @param cause  why the player died
     */
    record PlayerKilled(PlayerId player, PlayerId killer, DeathCause cause) implements GameUpdate {

        public PlayerKilled {
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(cause, "cause");
        }
    }

    /** The player went from one place to an adjacent one. */
    record PlayerMoved(PlayerId player, String from, String to) implements GameUpdate {
    }

    /**
     * Day became night or night became day.
     *
     * @param phase the new phase
     * @param day   number of the current day (1 for the first day and the night after it)
     */
    record PhaseChanged(Phase phase, int day) implements GameUpdate {
    }

    /**
     * A werewolf marked a player for the night.
     *
     * @param marker the werewolf
     * @param target the marked player
     */
    record PlayerMarked(PlayerId marker, PlayerId target) implements GameUpdate {
    }

    /**
     * A vote was accepted. Deliberately without its target: votes stay secret until the end of the day.
     *
     * @param voter the player who voted
     */
    record VoteCast(PlayerId voter) implements GameUpdate {
    }

    /**
     * End of the vote of a day.
     *
     * @param day        number of the day that ends
     * @param votes      number of votes against each player who got at least one
     * @param eliminated the only most voted player, {@code null} if nobody voted or on a tie
     */
    record VoteResult(int day, Map<PlayerId, Integer> votes, PlayerId eliminated) implements GameUpdate {

        public VoteResult {
            // Keeps the order of the players (Map.copyOf would not).
            votes = Collections.unmodifiableMap(new LinkedHashMap<>(votes));
        }
    }
}
