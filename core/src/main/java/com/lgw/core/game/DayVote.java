package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The ballots of the current day: who votes against whom. Mutable, confined to the thread of its game.
 *
 * <p>Each voter has at most one ballot: voting again replaces it. The ballots stay secret until
 * {@link #count} at the end of the day.
 */
final class DayVote {

    private final Map<PlayerId, PlayerId> ballots = new HashMap<>();

    void cast(PlayerId voter, PlayerId target) {
        ballots.put(Objects.requireNonNull(voter, "voter"), Objects.requireNonNull(target, "target"));
    }

    Optional<PlayerId> ballotOf(PlayerId voter) {
        return Optional.ofNullable(ballots.get(voter));
    }

    /**
     * Counts the ballots whose voter and target both still count (e.g. are alive).
     *
     * @param counts  whether the ballots of a voter, and the votes against a target, count
     * @param players order of the result
     * @return the number of votes against each player who got at least one, in the order of {@code players}
     */
    Map<PlayerId, Integer> count(Predicate<PlayerId> counts, List<PlayerId> players) {
        Map<PlayerId, Integer> totals = new HashMap<>();
        ballots.forEach((voter, target) -> {
            if (counts.test(voter) && counts.test(target)) {
                totals.merge(target, 1, Integer::sum);
            }
        });
        Map<PlayerId, Integer> ordered = new LinkedHashMap<>();
        players.forEach(player -> {
            if (totals.containsKey(player)) {
                ordered.put(player, totals.get(player));
            }
        });
        return ordered;
    }

    void clear() {
        ballots.clear();
    }

    /**
     * Drops the ballot of a player and the ballots against them (e.g. when they die).
     */
    void forget(PlayerId player) {
        ballots.remove(player);
        ballots.values().removeIf(player::equals);
    }

    /**
     * @return the only player with the most votes, empty if nobody got a vote or if several are tied
     */
    static Optional<PlayerId> mostVoted(Map<PlayerId, Integer> votes) {
        List<PlayerId> leaders = Tally.leaders(votes);
        return leaders.size() == 1 ? Optional.of(leaders.getFirst()) : Optional.empty();
    }
}
