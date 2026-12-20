package com.lgw.backend.game;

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
    /** Team of each player, in the order of the configuration. */
    private final Map<String, String> teams;
    private final Map<String, Boolean> alive = new LinkedHashMap<>();

    private GameStatus status = GameStatus.RUNNING;
    private String winningTeam;
    private List<String> winners;
    private String interruptionReason;

    /**
     * @param playerOrder players in the order of the configuration (may be {@code null}: order of the assignments)
     * @param assignments team of each player, as given by the core
     */
    Game(String id, String createdBy, Instant createdAt, List<String> playerOrder, Map<String, String> assignments) {
        this.id = id;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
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
    }

    String id() {
        return id;
    }

    synchronized GameStatus status() {
        return status;
    }

    synchronized boolean hasPlayer(String player) {
        return teams.containsKey(player);
    }

    synchronized void kill(String player) {
        alive.replace(player, false);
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
        teams.forEach((player, team) -> players.add(new GameView.PlayerView(player, team, alive.get(player))));
        return new GameView(id, status, List.copyOf(players), winningTeam, winners, interruptionReason,
                createdBy, createdAt);
    }
}
