package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

/**
 * The marks of the werewolves during the current night: who marked whom. Mutable, confined to the
 * thread of its game.
 *
 * <p>A werewolf may mark any number of players, each at most once. When the night ends, the most
 * marked player dies.
 */
final class NightMarks {

    /** Marker → marked players, in marking order. */
    private final Map<PlayerId, Set<PlayerId>> marks = new HashMap<>();

    /**
     * @return {@code false} if the marker had already marked this player
     */
    boolean mark(PlayerId marker, PlayerId target) {
        Objects.requireNonNull(marker, "marker");
        Objects.requireNonNull(target, "target");
        return marks.computeIfAbsent(marker, unused -> new LinkedHashSet<>()).add(target);
    }

    /**
     * Lists the marks whose marker and target both still count (e.g. are alive).
     *
     * @param counts  whether the marks of a marker, and the marks on a target, count
     * @param players order of the result, and of the markers of each player
     * @return the markers of each player who has at least one mark
     */
    Map<PlayerId, List<PlayerId>> byTarget(Predicate<PlayerId> counts, List<PlayerId> players) {
        Map<PlayerId, List<PlayerId>> result = new LinkedHashMap<>();
        for (PlayerId target : players) {
            if (!counts.test(target)) {
                continue;
            }
            List<PlayerId> markers = players.stream()
                    .filter(marker -> counts.test(marker) && marks.getOrDefault(marker, Set.of()).contains(target))
                    .toList();
            if (!markers.isEmpty()) {
                result.put(target, markers);
            }
        }
        return result;
    }

    void clear() {
        marks.clear();
    }

    /**
     * Drops the marks of a player and the marks on them (e.g. when they die).
     */
    void forget(PlayerId player) {
        marks.remove(player);
        marks.values().forEach(targets -> targets.remove(player));
    }

    /**
     * @return the most marked player, drawn at random among the tied ones; empty if nobody is marked
     */
    static Optional<PlayerId> mostMarked(Map<PlayerId, List<PlayerId>> byTarget, RandomGenerator random) {
        Map<PlayerId, Integer> counts = new LinkedHashMap<>();
        byTarget.forEach((target, markers) -> counts.put(target, markers.size()));
        List<PlayerId> leaders = Tally.leaders(counts);
        if (leaders.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(leaders.size() == 1 ? leaders.getFirst() : leaders.get(random.nextInt(leaders.size())));
    }
}
