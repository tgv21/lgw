package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.DeathCause;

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
 * Everything recorded for the end of the coming (or current) night: the marks of the werewolves, the
 * protections, the infections and the deaths scheduled for dawn. Mutable, confined to the thread of its game.
 *
 * <p>It only records and chooses: {@link #close} tells what the night decided, the game applies it.
 */
final class NightState {

    /** A death scheduled for the end of the current night. */
    record DawnKill(PlayerId killer, PlayerId victim, DeathCause cause) {

        DawnKill {
            Objects.requireNonNull(killer, "killer");
            Objects.requireNonNull(victim, "victim");
            Objects.requireNonNull(cause, "cause");
        }
    }

    /**
     * What a night decided, before anyone dies of it.
     *
     * @param marks     the markers of each marked player (only living markers and targets)
     * @param victim    the victim of the werewolves, empty if nobody is marked or if they are protected
     * @param infection whether the victim is infected instead of killed
     * @param dawnKills the deaths scheduled by living killers, in scheduling order
     */
    record Outcome(Map<PlayerId, List<PlayerId>> marks, Optional<PlayerId> victim, boolean infection,
                   List<DawnKill> dawnKills) {
    }

    /** A protection already given, remembered after the night it was made for. */
    private record PastProtection(int day, PlayerId target) {
    }

    private final NightMarks marks = new NightMarks();
    /** Protected player of each bodyguard, for the coming (or current) night. */
    private final Map<PlayerId, PlayerId> protections = new HashMap<>();
    /** Last protection of each bodyguard: it outlives the night, and even the death of the bodyguard. */
    private final Map<PlayerId, PastProtection> lastProtections = new HashMap<>();
    /** Deaths scheduled for the end of the current night, by killer, in scheduling order. */
    private final Map<PlayerId, DawnKill> dawnKills = new LinkedHashMap<>();
    /** Infect fathers who armed an infection for the current night. */
    private final Set<PlayerId> infectors = new LinkedHashSet<>();

    /**
     * @return {@code false} if the marker had already marked this player
     */
    boolean mark(PlayerId marker, PlayerId target) {
        return marks.mark(marker, target);
    }

    /**
     * @param isAlive whether a player is alive: only living markers and living targets count
     * @param players order of the result, and of the markers of each player
     * @return the markers of each marked player
     */
    Map<PlayerId, List<PlayerId>> marksByTarget(Predicate<PlayerId> isAlive, List<PlayerId> players) {
        return marks.byTarget(isAlive, players);
    }

    /**
     * @param day the current day
     */
    void protect(PlayerId protector, PlayerId target, int day) {
        protections.put(Objects.requireNonNull(protector, "protector"), Objects.requireNonNull(target, "target"));
        lastProtections.put(protector, new PastProtection(day, target));
    }

    /**
     * @return the player whom the last protection of the protector, if made on {@code day}, was for
     */
    Optional<PlayerId> protectedOn(PlayerId protector, int day) {
        return Optional.ofNullable(lastProtections.get(protector))
                .filter(last -> last.day() == day)
                .map(PastProtection::target);
    }

    /** Replaces the previous death scheduled by the same killer. */
    void scheduleDawnKill(DawnKill kill) {
        dawnKills.put(kill.killer(), kill);
    }

    void armInfection(PlayerId infector) {
        infectors.add(Objects.requireNonNull(infector, "infector"));
    }

    /**
     * Drops everything recorded by a player who dies, and against them, so that nothing of it counts again
     * if they come back to life. The protections of others for them stay.
     */
    void forget(PlayerId player) {
        marks.forget(player);
        protections.remove(player);
        dawnKills.remove(player);
        dawnKills.values().removeIf(kill -> kill.victim().equals(player));
        infectors.remove(player);
    }

    /**
     * Ends the night: chooses every victim, then clears what was recorded for it. Only what living players
     * recorded counts.
     *
     * @param isAlive whether a player is alive
     * @param players the players, in configuration order
     * @param random  draws the victim of the werewolves among the most marked players on a tie
     */
    Outcome close(Predicate<PlayerId> isAlive, List<PlayerId> players, RandomGenerator random) {
        Map<PlayerId, List<PlayerId>> finalMarks = marksByTarget(isAlive, players);
        Optional<PlayerId> victim = NightMarks.mostMarked(finalMarks, random)
                .filter(marked -> !isProtected(marked, isAlive));
        Outcome outcome = new Outcome(finalMarks, victim, infectors.stream().anyMatch(isAlive),
                dawnKills.values().stream().filter(kill -> isAlive.test(kill.killer())).toList());
        marks.clear();
        protections.clear();
        dawnKills.clear();
        infectors.clear();
        return outcome;
    }

    private boolean isProtected(PlayerId player, Predicate<PlayerId> isAlive) {
        return protections.entrySet().stream()
                .anyMatch(protection -> protection.getValue().equals(player) && isAlive.test(protection.getKey()));
    }
}
