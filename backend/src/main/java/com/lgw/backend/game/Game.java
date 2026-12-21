package com.lgw.backend.game;

import com.lgw.backend.map.GameMap;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The backend's copy of a game refereed by the core. Updated from the core's messages only:
 * the core is the referee, the backend just records the outcome. Thread-safe.
 */
final class Game {

    private final String id;
    private final String createdBy;
    private final Instant createdAt;
    private final String mapName;
    /** Role of each player, in the order of the configuration. Fixed for the whole game. */
    private final Map<String, String> roles;
    /** Team of each player: the base team of their role at the start. */
    private final Map<String, String> teams = new LinkedHashMap<>();
    /** How each player is shown (Discord name and avatar); the id as name when unknown. */
    private final Map<String, PlayerProfile> profiles = new LinkedHashMap<>();
    private final Map<String, Boolean> alive = new LinkedHashMap<>();
    /** Place of each living player on the map. */
    private final Map<String, String> positions = new LinkedHashMap<>();
    /** Who killed each player killed by an ability (admin kills have no killer). */
    private final Map<String, String> killers = new LinkedHashMap<>();
    /** Why each dead player died ({@code ADMIN}, {@code NIGHT_KILL}, {@code VOTE}), when the core said it. */
    private final Map<String, String> deathCauses = new LinkedHashMap<>();
    /** Who voted during the current day, and against whom ({@code null} if the backend does not know). */
    private final Map<String, String> votes = new LinkedHashMap<>();
    /** The vote of each day that ended, oldest first. */
    private final List<GameView.VoteResultView> voteResults = new ArrayList<>();
    private final Duration phaseDuration;
    /** Whether the players see the roles still in play while the game runs (a setting of the backend only). */
    private final boolean compositionVisible;

    private GameMap map;
    private GameStatus status = GameStatus.RUNNING;
    private Phase phase;
    private int day;
    private Instant phaseStartedAt;
    private String winningTeam;
    private List<String> winners;
    private String interruptionReason;

    /**
     * @param map         copy of the map set, or {@code null} if the stored maps were not loaded yet
     * @param playerOrder players in the order of the configuration (may be {@code null}: order of the roles)
     * @param start       roles, teams, starting places and phase given by the core
     * @param profiles    how each player is shown (may be {@code null} or partial: the id is shown)
     * @param compositionVisible whether the players see the roles still in play while the game runs
     */
    Game(String id, String createdBy, Instant createdAt, GameMap map, List<String> playerOrder, Start start,
         Map<String, PlayerProfile> profiles, boolean compositionVisible) {
        this.id = id;
        this.compositionVisible = compositionVisible;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.mapName = start.map();
        this.map = map;
        this.phase = start.phase();
        this.day = start.day();
        this.phaseDuration = start.phaseDuration();
        this.phaseStartedAt = createdAt;
        this.roles = new LinkedHashMap<>();
        if (playerOrder != null) {
            for (String player : playerOrder) {
                if (start.roles().containsKey(player)) {
                    roles.put(player, start.roles().get(player));
                }
            }
        }
        start.roles().forEach(roles::putIfAbsent);
        start.teams().keySet().forEach(player -> roles.putIfAbsent(player, null));
        roles.keySet().forEach(player -> {
            teams.put(player, start.teams().get(player));
            alive.put(player, true);
            this.profiles.put(player, profileOf(player, profiles));
            if (start.positions().containsKey(player)) {
                positions.put(player, start.positions().get(player));
            }
        });
    }

    /**
     * How the core started a game ({@code GAME_CREATED}).
     *
     * @param roles     role of each player
     * @param teams     team of each player
     * @param positions starting place of each player
     */
    record Start(String map, Map<String, String> roles, Map<String, String> teams, Map<String, String> positions,
                 Phase phase, int day, Duration phaseDuration) {

        Start {
            roles = roles == null ? Map.of() : roles;
            teams = teams == null ? Map.of() : teams;
            positions = positions == null ? Map.of() : positions;
            phase = phase == null ? Phase.DAY : phase;
        }
    }

    private static PlayerProfile profileOf(String player, Map<String, PlayerProfile> profiles) {
        PlayerProfile profile = profiles == null ? null : profiles.get(player);
        if (profile == null) {
            return new PlayerProfile(player, null);
        }
        return profile.name() == null ? new PlayerProfile(player, profile.avatarUrl()) : profile;
    }

    String id() {
        return id;
    }

    String mapName() {
        return mapName;
    }

    synchronized GameMap map() {
        return map;
    }

    synchronized void attachMap(GameMap map) {
        if (this.map == null) {
            this.map = map;
        }
    }

    synchronized GameStatus status() {
        return status;
    }

    synchronized boolean hasPlayer(String player) {
        return roles.containsKey(player);
    }

    synchronized boolean isAlive(String player) {
        return Boolean.TRUE.equals(alive.get(player));
    }

    /**
     * The player dies and leaves the map.
     *
     * @param killer the player whose ability killed them, {@code null} for an administration kill or a vote
     * @param cause  why the player died ({@code ADMIN}, {@code NIGHT_KILL}, {@code VOTE}), {@code null} if unknown
     */
    synchronized void kill(String player, String killer, String cause) {
        alive.replace(player, false);
        positions.remove(player);
        if (killer != null) {
            killers.put(player, killer);
        }
        if (cause != null) {
            deathCauses.put(player, cause);
        }
        // The core drops the vote of a player who dies during the day.
        votes.remove(player);
    }

    /**
     * The player voted during the current day; a new vote replaces the previous one.
     *
     * @param target against whom, {@code null} if unknown (the core does not say it)
     */
    synchronized void vote(String voter, String target) {
        votes.put(voter, target);
    }

    /** The day is over: its votes are revealed, and the next day starts without votes. */
    synchronized void endVote(int day, Map<String, Integer> counts, String eliminated) {
        voteResults.add(new GameView.VoteResultView(day,
                Collections.unmodifiableMap(new LinkedHashMap<>(counts)), eliminated));
        votes.clear();
    }

    synchronized void move(String player, String to) {
        if (Boolean.TRUE.equals(alive.get(player))) {
            positions.put(player, to);
        }
    }

    /** Day became night, or night became day, at {@code at}. */
    synchronized void changePhase(Phase phase, int day, Instant at) {
        this.phase = phase;
        this.day = day;
        this.phaseStartedAt = at;
        // Votes only last a day (VOTE_RESULT already cleared them, unless it was lost).
        votes.clear();
    }

    synchronized void end(String winningTeam, List<String> winners) {
        status = GameStatus.ENDED;
        this.winningTeam = winningTeam;
        this.winners = winners == null ? List.of() : List.copyOf(winners);
    }

    synchronized void interrupt(String reason) {
        if (status == GameStatus.RUNNING) {
            status = GameStatus.INTERRUPTED;
            interruptionReason = reason;
        }
    }

    synchronized GameView view() {
        List<GameView.PlayerView> players = new ArrayList<>(roles.size());
        roles.forEach((player, role) -> {
            PlayerProfile profile = profiles.get(player);
            players.add(new GameView.PlayerView(player, profile.name(), profile.avatarUrl(), role, teams.get(player),
                    alive.get(player), positions.get(player), killers.get(player), deathCauses.get(player),
                    votes.containsKey(player), votes.get(player)));
        });
        Instant phaseEndsAt = status == GameStatus.RUNNING && phaseDuration != null && phaseStartedAt != null
                ? phaseStartedAt.plus(phaseDuration) : null;
        return new GameView(id, status, mapName, phase, day,
                phaseDuration == null ? 0 : phaseDuration.toSeconds(), phaseEndsAt,
                List.copyOf(players), List.copyOf(voteResults), compositionVisible, rolesInPlay(), winningTeam,
                winners, interruptionReason, createdBy, createdAt);
    }

    /** Number of living players of each role, the roles sorted by name (a role nobody alive has is left out). */
    private Map<String, Integer> rolesInPlay() {
        Map<String, Integer> counts = new TreeMap<>();
        roles.forEach((player, role) -> {
            if (role != null && Boolean.TRUE.equals(alive.get(player))) {
                counts.merge(role, 1, Integer::sum);
            }
        });
        return Collections.unmodifiableMap(new LinkedHashMap<>(counts));
    }
}
