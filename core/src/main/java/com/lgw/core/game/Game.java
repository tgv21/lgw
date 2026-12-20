package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Player;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.KillPlayerEvent;

import java.util.Collections;
import java.util.EnumSet;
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
 * The game is over as soon as only one team has living players.
 */
public final class Game {

    private final GameId id;
    private final Map<PlayerId, Player> players = new LinkedHashMap<>();
    private Team winningTeam;

    /**
     * @param id          id of the game
     * @param assignments team of each player (non-empty)
     */
    public Game(GameId id, Map<PlayerId, Team> assignments) {
        this.id = Objects.requireNonNull(id, "id");
        Objects.requireNonNull(assignments, "assignments");
        if (assignments.isEmpty()) {
            throw new IllegalArgumentException("a game needs at least one player");
        }
        assignments.forEach((playerId, team) -> players.put(playerId, new Player(playerId, team)));
        evaluateEnd();
    }

    public GameId id() {
        return id;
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
        evaluateEnd();
        return EventOutcome.applied();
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
