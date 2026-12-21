package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.map.MapState;
import com.lgw.core.role.Ability;
import com.lgw.core.role.AbilityGrant;
import com.lgw.core.role.Role;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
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
 * The game starts on day 1, during the day, and alternates day and night ({@link #advancePhase()},
 * driven by the session). It is over as soon as only one team has living players: this is checked
 * before and after every event and every phase change, so a change of team made outside an event is
 * taken into account at the next one. Every living player stands on a place of the map; dead
 * players leave the map. Abilities are limited by the {@link com.lgw.core.role.UsageLimit} their role
 * grants them with. During each day the players able to {@link Ability#VOTE} vote in secret; when
 * the day ends, the votes are revealed and the most voted player is eliminated.
 */
public final class Game {

    private final GameSetup setup;
    private final MapState mapState;
    private final InstantSource clock;
    private final Map<PlayerId, Player> players = new LinkedHashMap<>();
    private final Map<PlayerId, Instant> lastMoves = new HashMap<>();
    private final DayVote dayVote = new DayVote();
    private Phase phase = Phase.DAY;
    private int day = 1;
    private Team winningTeam;

    /**
     * @param setup roles, map, starting places and phase duration
     * @param clock time source of the movement cooldown
     */
    public Game(GameSetup setup, InstantSource clock) {
        this.setup = Objects.requireNonNull(setup, "setup");
        this.clock = Objects.requireNonNull(clock, "clock");
        setup.roles().forEach((playerId, role) -> players.put(playerId, new Player(playerId, role)));
        this.mapState = new MapState(setup.map().graph(), setup.positions());
        evaluateEnd();
    }

    public GameId id() {
        return setup.gameId();
    }

    public MapDefinition map() {
        return setup.map();
    }

    public Phase phase() {
        return phase;
    }

    public int day() {
        return day;
    }

    /**
     * @return the current moment of the day/night cycle
     */
    public GameTime time() {
        return new GameTime(day, phase);
    }

    public Duration phaseDuration() {
        return setup.phaseDuration();
    }

    /**
     * @return roles, teams and starting places, phase at the start
     */
    public GameStart start() {
        return new GameStart(id(), map().name(), setup.roles(), teams(), setup.positions(), Phase.DAY, 1,
                phaseDuration());
    }

    /**
     * @return the current team of each player, in configuration order
     */
    public Map<PlayerId, Team> teams() {
        Map<PlayerId, Team> teams = new LinkedHashMap<>();
        players.values().forEach(player -> teams.put(player.id(), player.team()));
        return Collections.unmodifiableMap(teams);
    }

    /**
     * @return the role of each player, in configuration order
     */
    public Map<PlayerId, Role> roles() {
        return setup.roles();
    }

    public Optional<Player> player(PlayerId playerId) {
        return Optional.ofNullable(players.get(playerId));
    }

    /**
     * @return the player a voter votes against today (empty if they have not voted, or once the day is over)
     */
    public Optional<PlayerId> voteOf(PlayerId voter) {
        return dayVote.ballotOf(voter);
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
        return Optional.of(new GameResult(id(), winningTeam, winners));
    }

    /**
     * Switches day to night or night to day (a new day starts after each night). When a day ends, its
     * vote is counted first: the result is revealed and the most voted player is eliminated; if that
     * ends the game, the night does not start.
     *
     * @return what changed (vote result, elimination, phase change), or nothing if the game is over
     */
    public List<GameUpdate> advancePhase() {
        evaluateEnd();
        if (isOver()) {
            return List.of();
        }
        List<GameUpdate> updates = new ArrayList<>();
        if (phase == Phase.DAY) {
            updates.addAll(closeVote());
            evaluateEnd();
            if (isOver()) {
                return List.copyOf(updates);
            }
        }
        phase = phase.next();
        if (phase == Phase.DAY) {
            day++;
        }
        evaluateEnd();
        updates.add(new GameUpdate.PhaseChanged(phase, day));
        return List.copyOf(updates);
    }

    /** Only the ballots of living voters against living players count. */
    private List<GameUpdate> closeVote() {
        Map<PlayerId, Integer> votes = dayVote.count(this::isAlive, List.copyOf(players.keySet()));
        dayVote.clear();
        Optional<PlayerId> eliminated = DayVote.mostVoted(votes);
        List<GameUpdate> updates = new ArrayList<>();
        updates.add(new GameUpdate.VoteResult(day, votes, eliminated.orElse(null)));
        eliminated.ifPresent(player -> updates.add(die(players.get(player), null, DeathCause.VOTE)));
        return updates;
    }

    private boolean isAlive(PlayerId playerId) {
        Player player = players.get(playerId);
        return player != null && player.isAlive();
    }

    /**
     * Checks the event against the rules and applies it if it is valid.
     */
    public EventOutcome apply(GameEvent event) {
        Objects.requireNonNull(event, "event");
        evaluateEnd();
        if (isOver()) {
            return EventOutcome.rejected("game is over");
        }
        EventOutcome outcome = switch (event) {
            case KillPlayerEvent kill -> applyKill(kill);
            case MovePlayerEvent move -> applyMove(move);
            case UseAbilityEvent use -> applyAbility(use);
        };
        evaluateEnd();
        return outcome;
    }

    private EventOutcome applyKill(KillPlayerEvent kill) {
        Player target = players.get(kill.target());
        if (target == null) {
            return EventOutcome.rejected("unknown player: " + kill.target());
        }
        if (!target.isAlive()) {
            return EventOutcome.rejected("player " + kill.target() + " is already dead");
        }
        return EventOutcome.applied(die(target, null, DeathCause.ADMIN));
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

    private EventOutcome applyAbility(UseAbilityEvent use) {
        Player user = players.get(use.user());
        if (user == null) {
            return EventOutcome.rejected("unknown player: " + use.user());
        }
        if (!user.isAlive()) {
            return EventOutcome.rejected("player " + use.user() + " is dead");
        }
        Optional<AbilityGrant> grant = user.role().grant(use.ability());
        if (grant.isEmpty()) {
            return EventOutcome.rejected("role " + user.role().name() + " cannot use " + use.ability());
        }
        GameTime now = time();
        if (!grant.get().limit().allows(user.usesOf(use.ability()), now)) {
            return EventOutcome.rejected(use.ability() + " already used (limit: "
                    + grant.get().limit().description() + ")");
        }
        EventOutcome outcome = switch (use.ability()) {
            case NIGHT_KILL -> nightKill(user, use.target());
            case VOTE -> vote(user, use.target());
        };
        if (outcome.accepted()) {
            user.recordUse(use.ability(), now);
        }
        return outcome;
    }

    /**
     * {@link Ability#NIGHT_KILL}: during the night, a living player on the same place.
     */
    private EventOutcome nightKill(Player killer, PlayerId targetId) {
        if (phase != Phase.NIGHT) {
            return EventOutcome.rejected(Ability.NIGHT_KILL + " can only be used during the night");
        }
        if (targetId == null) {
            return EventOutcome.rejected(Ability.NIGHT_KILL + " needs a target");
        }
        Player target = players.get(targetId);
        if (target == null) {
            return EventOutcome.rejected("unknown player: " + targetId);
        }
        if (target == killer) {
            return EventOutcome.rejected("a player cannot target themselves");
        }
        if (!target.isAlive()) {
            return EventOutcome.rejected("player " + targetId + " is already dead");
        }
        String place = mapState.positionOf(killer.id()).orElseThrow();
        if (!place.equals(mapState.positionOf(targetId).orElseThrow())) {
            return EventOutcome.rejected("player " + targetId + " is not on the same place");
        }
        return EventOutcome.applied(die(target, killer.id(), DeathCause.NIGHT_KILL));
    }

    /**
     * {@link Ability#VOTE}: during the day, against another living player, wherever they stand. The
     * ballot stays secret until the end of the day; voting again replaces it.
     */
    private EventOutcome vote(Player voter, PlayerId targetId) {
        if (phase != Phase.DAY) {
            return EventOutcome.rejected(Ability.VOTE + " can only be used during the day");
        }
        if (targetId == null) {
            return EventOutcome.rejected(Ability.VOTE + " needs a target");
        }
        Player target = players.get(targetId);
        if (target == null) {
            return EventOutcome.rejected("unknown player: " + targetId);
        }
        if (target == voter) {
            return EventOutcome.rejected("a player cannot target themselves");
        }
        if (!target.isAlive()) {
            return EventOutcome.rejected("player " + targetId + " is already dead");
        }
        dayVote.cast(voter.id(), targetId);
        return EventOutcome.applied(new GameUpdate.VoteCast(voter.id()));
    }

    private GameUpdate die(Player victim, PlayerId killer, DeathCause cause) {
        victim.kill();
        mapState.remove(victim.id());
        return new GameUpdate.PlayerKilled(victim.id(), killer, cause);
    }

    /** Once over, the game stays over: the winner never changes. */
    private void evaluateEnd() {
        if (isOver()) {
            return;
        }
        Set<Team> aliveTeams = EnumSet.noneOf(Team.class);
        for (Player player : players.values()) {
            if (player.isAlive()) {
                aliveTeams.add(player.team());
            }
        }
        // Players die one at a time, so the last team standing always keeps a living player.
        if (aliveTeams.size() == 1) {
            winningTeam = aliveTeams.iterator().next();
        }
    }
}
