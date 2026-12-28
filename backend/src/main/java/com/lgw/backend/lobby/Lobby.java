package com.lgw.backend.lobby;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** A lobby, mutable. Not thread-safe by itself: {@link LobbyService} synchronizes on it. */
final class Lobby {

    final String id;
    final Instant createdAt;
    LobbyStatus status = LobbyStatus.WAITING;
    String hostId;
    String map;
    /** Players per role, chosen by the host, or {@code null}: the default composition for the number of members. */
    Map<String, Integer> roles;
    /** Duration of a day and of a night chosen by the host, or {@code null}: the default one. */
    Integer phaseDurationSeconds;
    /** Minimum time between two moves of a player chosen by the host, or {@code null}: the default one. */
    Integer moveCooldownSeconds;
    /** Whether the players see the roles still in play during the game (the core does not know this setting). */
    boolean compositionVisible = true;
    /** Whether the players see how many of them each team has, even if the composition is hidden. */
    boolean teamsVisible;
    /** Players per team when the roles are drawn at the start, unknown to everybody; {@code null}: they are not. */
    Map<String, Integer> randomTeams;
    /** Whether a balanced composition is drawn at the start, see {@link BalancedDraw}. */
    boolean balancedRoles;
    /** Whether two players drawn at random are lovers from the start; there is then no cupid. */
    boolean randomCouple;
    /** Whether the seers are chatty: every seer of the game is then a {@link LobbyService#CHATTY_SEER}. */
    boolean chattySeer;
    final Map<String, LobbyView.Member> members = new LinkedHashMap<>();
    /** Number of open event streams of each player following the lobby (members or not). */
    final Map<String, Integer> streams = new HashMap<>();
    /** Members whose last stream closed: the removal waiting for them to come back, to cancel it. */
    final Map<String, Runnable> departures = new HashMap<>();
    String gameId;

    Lobby(String id, Instant createdAt, LobbyView.Member host, Settings settings) {
        this.id = id;
        this.createdAt = createdAt;
        this.hostId = host.id();
        apply(settings);
        members.put(host.id(), host);
    }

    void apply(Settings settings) {
        this.map = settings.map();
        this.balancedRoles = Boolean.TRUE.equals(settings.balancedRoles());
        this.randomCouple = Boolean.TRUE.equals(settings.randomCouple());
        this.chattySeer = Boolean.TRUE.equals(settings.chattySeer());
        this.roles = balancedRoles || settings.roles() == null ? null : withOneSeer(settings.roles());
        this.phaseDurationSeconds = settings.phaseDurationSeconds();
        this.moveCooldownSeconds = settings.moveCooldownSeconds();
        this.compositionVisible = !Boolean.FALSE.equals(settings.compositionVisible());
        this.teamsVisible = Boolean.TRUE.equals(settings.teamsVisible());
        this.randomTeams = balancedRoles || settings.randomTeams() == null ? null : new TreeMap<>(settings.randomTeams());
    }

    /** The current settings, as the host would choose them again. */
    Settings settings() {
        return new Settings(map, roles == null ? null : new LinkedHashMap<>(roles), phaseDurationSeconds,
                moveCooldownSeconds, compositionVisible, teamsVisible,
                randomTeams == null ? null : new TreeMap<>(randomTeams), balancedRoles, randomCouple, chattySeer);
    }

    /** The host only chooses seers: whether they are chatty is a setting of its own ({@link #chattySeer}). */
    private static Map<String, Integer> withOneSeer(Map<String, Integer> chosen) {
        Map<String, Integer> roles = new LinkedHashMap<>(chosen);
        Integer chatty = roles.remove(LobbyService.CHATTY_SEER);
        if (chatty != null) {
            roles.merge(LobbyService.SEER, chatty, Integer::sum);
        }
        return roles;
    }

    List<String> memberIds() {
        return new ArrayList<>(members.keySet());
    }

    /** Whether the player has the lobby open (at least one event stream). */
    boolean isConnected(String playerId) {
        return streams.getOrDefault(playerId, 0) > 0;
    }

    /**
     * What the host chooses.
     *
     * @param map                  name of the map set
     * @param roles                players per role, or {@code null} for the default composition
     * @param phaseDurationSeconds duration of a day and of a night, or {@code null} for the default one
     * @param moveCooldownSeconds  minimum time between two moves of a player (from 1 to the duration of a phase), or
     *                             {@code null} for the default one
     * @param compositionVisible   whether the players see the roles still in play during the game; {@code null}:
     *                             visible
     * @param teamsVisible         whether they see how many players each team has, even if the composition is hidden;
     *                             {@code null}: no
     * @param randomTeams          players per team ({@code VILLAGER}, {@code WEREWOLF}, {@code SOLO}): the roles are
     *                             then drawn when the game starts, and nobody knows them, not even the host
     *                             ({@code roles}, {@code compositionVisible} and {@code teamsVisible} are ignored);
     *                             {@code null}: not drawn
     * @param balancedRoles        whether a balanced composition is drawn when the game starts, nobody knowing it before
     *                             ({@code roles} and {@code randomTeams} are then ignored; {@code compositionVisible}
     *                             tells whether it is shown once the game runs); {@code null}: no
     * @param randomCouple         whether two players drawn at random are lovers from the start: no role may then form
     *                             couples (the cupid); {@code null}: no
     * @param chattySeer           whether the seers of the game, if any, are chatty seers; {@code null}: no
     */
    record Settings(String map, Map<String, Integer> roles, Integer phaseDurationSeconds,
                    Integer moveCooldownSeconds, Boolean compositionVisible, Boolean teamsVisible,
                    Map<String, Integer> randomTeams, Boolean balancedRoles, Boolean randomCouple,
                    Boolean chattySeer) {

        /** Settings with neither a balanced composition, nor a random couple, nor chatty seers. */
        Settings(String map, Map<String, Integer> roles, Integer phaseDurationSeconds,
                 Integer moveCooldownSeconds, Boolean compositionVisible, Boolean teamsVisible,
                 Map<String, Integer> randomTeams) {
            this(map, roles, phaseDurationSeconds, moveCooldownSeconds, compositionVisible, teamsVisible, randomTeams,
                    null, null, null);
        }

        /** Settings whose roles are not drawn at random. */
        Settings(String map, Map<String, Integer> roles, Integer phaseDurationSeconds,
                 Integer moveCooldownSeconds, Boolean compositionVisible, Boolean teamsVisible) {
            this(map, roles, phaseDurationSeconds, moveCooldownSeconds, compositionVisible, teamsVisible, null);
        }

        /** Settings whose teams are not counted for the players when the composition is hidden. */
        Settings(String map, Map<String, Integer> roles, Integer phaseDurationSeconds,
                 Integer moveCooldownSeconds, Boolean compositionVisible) {
            this(map, roles, phaseDurationSeconds, moveCooldownSeconds, compositionVisible, null);
        }

        /** Settings with the default move cooldown and a visible composition. */
        Settings(String map, Map<String, Integer> roles, Integer phaseDurationSeconds) {
            this(map, roles, phaseDurationSeconds, null, null);
        }
    }
}
