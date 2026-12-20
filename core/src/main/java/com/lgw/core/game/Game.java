package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Player;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.map.MapState;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * State and rules of a single game: the referee.
 *
 * <p>Not thread-safe: a game is owned by exactly one {@link com.lgw.core.session.GameSession} thread.
 * The game is over as soon as only one team has living players. Every living player stands on a place
 * of the map; dead players leave the map.
 */
public final class Game {

    private final GameId id;
    private final MapDefinition map;
    private final MapState mapState;
    private final InstantSource clock;
    private final Map<PlayerId, Player> players = new LinkedHashMap<>();
    private final Map<PlayerId, Instant> lastMoves = new HashMap<>();
    private final Map<PlayerId, String> startPositions;
    private Team winningTeam;

    /**
     * @param id          id of the game
     * @param assignments team of each player (non-empty)
     * @param map         map set of the game
     * @param positions   starting place of each player (same players as {@code assignments})
     * @param clock       time source of the movement cooldown
     */
    public Game(GameId id, Map<PlayerId, Team> assignments, MapDefinition map, Map<PlayerId, String> positions,
                InstantSource clock) {
        this.id = Objects.requireNonNull(id, "id");
        Objects.requireNonNull(assignments, "assignments");
        this.map = Objects.requireNonNull(map, "map");
        Objects.requireNonNull(positions, "positions");
        this.clock = Objects.requireNonNull(clock, "clock");
        if (assignments.isEmpty()) {
            throw new IllegalArgumentException("a game needs at least one player");
        }
        if (!assignments.keySet().equals(positions.keySet())) {
            throw new IllegalArgumentException("every player needs exactly one starting place");
        }
        assignments.forEach((playerId, team) -> players.put(playerId, new Player(playerId, team)));
        Map<PlayerId, String> ordered = new LinkedHashMap<>();
        players.keySet().forEach(playerId -> ordered.put(playerId, positions.get(playerId)));
        this.startPositions = Collections.unmodifiableMap(ordered);
        this.mapState = new MapState(map.graph(), ordered);
        evaluateEnd();
    }

    public GameId id() {
        return id;
    }

    public MapDefinition map() {
        return map;
    }

    /**
     * @return teams and starting places
     */
    public GameStart start() {
        return new GameStart(id, map.name(), assignments(), startPositions);
    }

    /**
     * @return the team of each player, in configuration order
     */
    public Map<PlayerId, Team> assignments() {
        Map<PlayerId, Team> assignments = new LinkedHashMap<>();
        players.values().forEach(player -> assignments.put(player.id(), player.team()));
        return Collections.unmodifiableMap(assignments);
    }

    public Optional<Player> player(PlayerId playerId) {
        return Optional.ofNullable(players.get(playerId));
    }

    /**
     * @return the current place of a living player (empty for a dead or unknown player)
     */
    public Optional<String> positionOf(PlayerId playerId) {
        return mapState.positionOf(playerId);
    }

    /**
     * @return number of living players on a place
     */
    public int occupancy(String place) {
        return mapState.occupancy(place);
    }

    public boolean isOver() {
        return winningTeam != null;
    }

    /**
     * @return the result of the game, present once the game is over
     */
    public Optional<GameResult> result() {
        if (!isOver()) {
            return Optional.empty();
        }
        List<PlayerId> winners = players.values().stream()
                .filter(player -> player.team() == winningTeam)
                .map(Player::id)
                .toList();
        return Optional.of(new GameResult(id, winningTeam, winners));
    }

    /**
     * Checks the event against the rules and applies it if it is valid.
     */
    public EventOutcome apply(GameEvent event) {
        Objects.requireNonNull(event, "event");
        if (isOver()) {
            return EventOutcome.rejected("game is over");
        }
        return switch (event) {
            case KillPlayerEvent kill -> applyKill(kill);
            case MovePlayerEvent move -> applyMove(move);
        };
    }

    private EventOutcome applyKill(KillPlayerEvent kill) {
        Player target = players.get(kill.target());
        if (target == null) {
            return EventOutcome.rejected("unknown player: " + kill.target());
        }
        if (!target.isAlive()) {
            return EventOutcome.rejected("player " + kill.target() + " is already dead");
        }
        target.kill();
        mapState.remove(target.id());
        evaluateEnd();
        return EventOutcome.applied(new GameUpdate.PlayerKilled(target.id()));
    }

    private EventOutcome applyMove(MovePlayerEvent move) {
        Player player = players.get(move.player());
        if (player == null) {
            return EventOutcome.rejected("unknown player: " + move.player());
        }
        if (!player.isAlive()) {
            return EventOutcome.rejected("player " + move.player() + " is dead");
        }
        String destination = move.destination();
        if (!mapState.graph().contains(destination)) {
            return EventOutcome.rejected("unknown place: " + destination);
        }
        String from = mapState.positionOf(player.id()).orElseThrow();
        if (!mapState.graph().areAdjacent(from, destination)) {
            return EventOutcome.rejected("place " + destination + " is not adjacent to " + from);
        }
        if (mapState.isFull(destination)) {
            return EventOutcome.rejected("place " + destination + " is full");
        }
        Instant now = clock.instant();
        Instant last = lastMoves.get(player.id());
        if (last != null) {
            Duration wait = Duration.between(now, last.plus(MovementRules.MOVE_COOLDOWN));
            if (wait.isPositive()) {
                return EventOutcome.rejected("player " + player.id() + " can move again in "
                        + Math.max(1, wait.toMillis()) + " ms");
            }
        }
        mapState.move(player.id(), destination);
        lastMoves.put(player.id(), now);
        return EventOutcome.applied(new GameUpdate.PlayerMoved(player.id(), from, destination));
    }

    private void evaluateEnd() {
        Set<Team> aliveTeams = EnumSet.noneOf(Team.class);
        for (Player player : players.values()) {
            if (player.isAlive()) {
                aliveTeams.add(player.team());
            }
        }
        // Events kill one player at a time, so the last team standing always keeps a living player.
        if (aliveTeams.size() == 1) {
            winningTeam = aliveTeams.iterator().next();
        }
    }
}
