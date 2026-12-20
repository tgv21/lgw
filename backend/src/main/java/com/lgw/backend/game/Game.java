package com.lgw.backend.game;

import com.lgw.backend.map.GameMap;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The backend's copy of a game refereed by the core. Updated from the core's messages only:
 * the core is the referee, the backend just records the outcome. Thread-safe.
 */
final class Game {

    private final String id;
    private final String createdBy;
    private final Instant createdAt;
    private final String mapName;
    /** Team of each player, in the order of the configuration. */
    private final Map<String, String> teams;
    /** How each player is shown (Discord name and avatar); the id as name when unknown. */
    private final Map<String, PlayerProfile> profiles = new LinkedHashMap<>();
    private final Map<String, Boolean> alive = new LinkedHashMap<>();
    /** Place of each living player on the map. */
    private final Map<String, String> positions = new LinkedHashMap<>();

    private GameMap map;
    private GameStatus status = GameStatus.RUNNING;
    private String winningTeam;
    private List<String> winners;
    private String interruptionReason;

    /**
     * @param map         copy of the map set, or {@code null} if the stored maps were not loaded yet
     * @param playerOrder players in the order of the configuration (may be {@code null}: order of the assignments)
     * @param assignments team of each player, as given by the core
     * @param positions   starting place of each player, as given by the core
     * @param profiles    how each player is shown (may be {@code null} or partial: the id is shown)
     */
    Game(String id, String createdBy, Instant createdAt, String mapName, GameMap map, List<String> playerOrder,
         Map<String, String> assignments, Map<String, String> positions, Map<String, PlayerProfile> profiles) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.mapName = mapName;
        this.map = map;
        this.teams = new LinkedHashMap<>();
        if (playerOrder != null) {
            for (String player : playerOrder) {
                if (assignments.containsKey(player)) {
                    teams.put(player, assignments.get(player));
                }
            }
        }
        assignments.forEach(teams::putIfAbsent);
        teams.keySet().forEach(player -> alive.put(player, true));
        teams.keySet().forEach(player ->
                this.profiles.put(player, profileOf(player, profiles)));
        teams.keySet().forEach(player -> {
            if (positions.containsKey(player)) {
                this.positions.put(player, positions.get(player));
            }
        });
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
        return teams.containsKey(player);
    }

    synchronized boolean isAlive(String player) {
        return Boolean.TRUE.equals(alive.get(player));
    }

    /** The player dies and leaves the map. */
    synchronized void kill(String player) {
        alive.replace(player, false);
        positions.remove(player);
    }

    synchronized void move(String player, String to) {
        if (Boolean.TRUE.equals(alive.get(player))) {
            positions.put(player, to);
        }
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
        List<GameView.PlayerView> players = new ArrayList<>(teams.size());
        teams.forEach((player, team) ->
                players.add(new GameView.PlayerView(player, profiles.get(player).name(), profiles.get(player).avatarUrl(),
                        team, alive.get(player),
                        positions.get(player))));
        return new GameView(id, status, mapName, List.copyOf(players), winningTeam, winners, interruptionReason,
                createdBy, createdAt);
    }
}
