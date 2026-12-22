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
import com.lgw.core.game.ability.AbilityContext;
import com.lgw.core.game.ability.AbilityRules;
import com.lgw.core.game.ability.ActiveAbility;
import com.lgw.core.game.ability.PassiveAbility;
import com.lgw.core.game.ability.VoteAbility;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.map.MapNode;
import com.lgw.core.map.MapState;
import com.lgw.core.role.Ability;
import com.lgw.core.role.AbilityGrant;
import com.lgw.core.role.Role;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * State and rules of a single game: the referee.
 *
 * <p>Not thread-safe: a game is owned by exactly one {@link com.lgw.core.session.GameSession} thread.
 * The game starts on day 1, during the day, and alternates day and night ({@link #advancePhase()},
 * driven by the session). It is over as soon as only one side has living players (a side is a team,
 * but every {@link Team#SOLO} player is a side of their own): this is checked before and after every
 * event and every phase change, so a change of team made outside an event is taken into account at the
 * next one. Every living player stands on a place of the map; dead players leave the map, and most
 * deaths leave a {@link Corpse} on the place for one day ({@link DeathCause#leavesCorpse()}). A player may move at most {@linkplain Player#speed() speed} times per phase,
 * and at most once every {@link MovementRules#MOVE_COOLDOWN}. Abilities are limited by the
 * {@link com.lgw.core.role.UsageLimit} their role grants them with; what each ability does is defined by
 * its {@link AbilityRules rule}, and the game calls the hooks of the {@link PassiveAbility passive} ones.
 * During each day but the first, the players able to {@link Ability#VOTE} vote in secret; when the day
 * ends, the votes are revealed and the most voted player is eliminated (unless a passive ability, such
 * as {@link Ability#VILLAGE_IDIOT}, saves them). During each night the werewolves {@link Ability#MARK}
 * players on their place; when the night ends, the most marked player dies (drawn at random on a tie),
 * unless a living bodyguard {@link Ability#PROTECT protected} them during the day.
 */
public final class Game {

    /** First day with a vote: there is no vote on day 1. */
    public static final int FIRST_VOTE_DAY = VoteAbility.FIRST_VOTE_DAY;

    private final GameSetup setup;
    private final MapState mapState;
    private final InstantSource clock;
    private final Map<PlayerId, Player> players = new LinkedHashMap<>();
    private final Map<PlayerId, Instant> lastMoves = new HashMap<>();
    private final RandomGenerator random;
    private final DayVote dayVote = new DayVote();
    private final NightMarks nightMarks = new NightMarks();
    /** Protected player of each bodyguard, for the coming (or current) night. */
    private final Map<PlayerId, PlayerId> protections = new HashMap<>();
    /** Last protection of each bodyguard: the day it was made, and the protected player. */
    private final Map<PlayerId, Map.Entry<Integer, PlayerId>> lastProtections = new HashMap<>();
    /** Corpses lying on the map, in order of death. */
    private final Map<PlayerId, Corpse> corpses = new LinkedHashMap<>();
    private final AbilityContext context = new Context();
    private Phase phase = Phase.DAY;
    private int day = 1;
    private GameResult result;

    /**
     * @param setup roles, map, starting places and phase duration
     * @param clock  time source of the movement cooldown
     * @param random draws the victim of the werewolves among the most marked players on a tie
     */
    public Game(GameSetup setup, InstantSource clock, RandomGenerator random) {
        this.setup = Objects.requireNonNull(setup, "setup");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.random = Objects.requireNonNull(random, "random");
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
     * @return roles, teams, speeds and starting places, phase at the start
     */
    public GameStart start() {
        return new GameStart(id(), map().name(), setup.roles(), teams(), speeds(), setup.positions(), Phase.DAY, 1,
                phaseDuration());
    }

    /**
     * @return the current speed of each player, in configuration order
     */
    public Map<PlayerId, Integer> speeds() {
        Map<PlayerId, Integer> speeds = new LinkedHashMap<>();
        players.values().forEach(player -> speeds.put(player.id(), player.speed()));
        return Collections.unmodifiableMap(speeds);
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
     * @return the current marks of the night: the markers of each marked player, in player order (only
     *         living markers and living targets; empty during the day)
     */
    public Map<PlayerId, List<PlayerId>> marks() {
        return Collections.unmodifiableMap(nightMarks.byTarget(this::isAlive, List.copyOf(players.keySet())));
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

    /**
     * @return the corpses lying on the map, in order of death
     */
    public List<Corpse> corpses() {
        return List.copyOf(corpses.values());
    }

    public boolean isOver() {
        return result != null;
    }

    /**
     * @return the result of the game, present once the game is over
     */
    public Optional<GameResult> result() {
        return Optional.ofNullable(result);
    }

    /**
     * Switches day to night or night to day (a new day starts after each night). When a day ends, its
     * vote is counted first (except on day 1, which has no vote): the result is revealed and the most
     * voted player is eliminated (or saved by a passive ability). When a night ends, the most marked
     * player dies, unless protected. If a death ends the game, the next phase does not start. Otherwise
     * the passive abilities are told that the new phase started (e.g. {@link Ability#NIGHT_SPEED}), and
     * the corpses lying there for one day disappear.
     *
     * @return what changed (vote result, deaths, corpses, phase change, corpses removed), or nothing if
     *         the game is over
     */
    public List<GameUpdate> advancePhase() {
        evaluateEnd();
        if (isOver()) {
            return List.of();
        }
        List<GameUpdate> updates = new ArrayList<>();
        if (phase == Phase.NIGHT) {
            updates.addAll(closeMarks());
        } else if (day >= FIRST_VOTE_DAY) {
            updates.addAll(closeVote());
        }
        evaluateEnd();
        if (isOver()) {
            return List.copyOf(updates);
        }
        phase = phase.next();
        if (phase == Phase.DAY) {
            day++;
        }
        startPhase();
        evaluateEnd();
        updates.add(new GameUpdate.PhaseChanged(phase, day));
        updates.addAll(removeExpiredCorpses());
        return List.copyOf(updates);
    }

    private List<GameUpdate> removeExpiredCorpses() {
        GameTime now = time();
        List<GameUpdate> updates = new ArrayList<>();
        corpses.values().removeIf(corpse -> {
            if (!corpse.expiredAt(now)) {
                return false;
            }
            updates.add(new GameUpdate.CorpseRemoved(corpse.player(), corpse.place()));
            return true;
        });
        return updates;
    }

    /**
     * Tells the passive abilities that the new phase started: every player of a role granting one,
     * dead or alive, revoked or not, so that a temporary effect is always undone as it was done.
     */
    private void startPhase() {
        for (Player player : players.values()) {
            for (AbilityGrant grant : player.role().abilities()) {
                AbilityRules.passive(grant.ability()).ifPresent(passive -> passive.onPhaseStarted(player, phase));
            }
        }
    }

    /**
     * @return the passive abilities of a player that still apply (not revoked), in role order
     */
    private static List<PassiveAbility> activePassives(Player player) {
        return player.role().abilities().stream()
                .map(AbilityGrant::ability)
                .filter(player::hasAbility)
                .flatMap(ability -> AbilityRules.passive(ability).stream())
                .toList();
    }

    /** Only the ballots of living voters against living players count. */
    private List<GameUpdate> closeVote() {
        Map<PlayerId, Integer> votes = dayVote.count(this::isAlive, List.copyOf(players.keySet()));
        dayVote.clear();
        Optional<PlayerId> eliminated = DayVote.mostVoted(votes);
        List<GameUpdate> updates = new ArrayList<>();
        updates.add(new GameUpdate.VoteResult(day, votes, eliminated.orElse(null)));
        eliminated.ifPresent(playerId -> updates.addAll(eliminate(players.get(playerId))));
        return updates;
    }

    /** The first passive ability that saves the player wins; otherwise the player dies. */
    private List<GameUpdate> eliminate(Player player) {
        for (PassiveAbility passive : activePassives(player)) {
            Optional<List<GameUpdate>> instead = passive.onVotedOut(player);
            if (instead.isPresent()) {
                return instead.get();
            }
        }
        return die(player, null, DeathCause.VOTE);
    }

    /**
     * Only the marks of living markers on living players count. The victim survives if a living
     * bodyguard protects them. Marks and protections are then cleared.
     */
    private List<GameUpdate> closeMarks() {
        Map<PlayerId, List<PlayerId>> marks = marks();
        Optional<PlayerId> victim = NightMarks.mostMarked(marks, random);
        boolean saved = victim.isPresent() && isProtected(victim.get());
        nightMarks.clear();
        protections.clear();
        return victim.filter(unused -> !saved)
                .map(player -> die(players.get(player), null, DeathCause.WEREWOLVES))
                .orElse(List.of());
    }

    private boolean isProtected(PlayerId playerId) {
        return protections.entrySet().stream()
                .anyMatch(protection -> protection.getValue().equals(playerId) && isAlive(protection.getKey()));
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
        return new EventOutcome(true, null, die(target, null, DeathCause.ADMIN));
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
        GameTime time = time();
        if (player.movesDuring(time) >= player.speed()) {
            return EventOutcome.rejected("player " + player.id() + " has no move left this phase (speed: "
                    + player.speed() + ")");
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
        player.recordMove(time);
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
        Ability ability = use.ability();
        Optional<AbilityGrant> grant = user.role().grant(ability);
        if (grant.isEmpty()) {
            return EventOutcome.rejected("role " + user.role().name() + " cannot use " + ability);
        }
        Optional<ActiveAbility> rule = AbilityRules.active(ability);
        if (rule.isEmpty()) {
            return EventOutcome.rejected(ability + " is passive and cannot be used");
        }
        if (user.isRevoked(ability)) {
            return EventOutcome.rejected("player " + user.id() + " can no longer use " + ability);
        }
        GameTime now = time();
        if (!grant.get().limit().allows(user.usesOf(ability), now)) {
            return EventOutcome.rejected(ability + " already used (limit: " + grant.get().limit().description() + ")");
        }
        EventOutcome outcome = rule.get().use(context, user, use.target());
        if (!outcome.accepted()) {
            return outcome;
        }
        user.recordUse(ability, now);
        List<GameUpdate> updates = new ArrayList<>(outcome.updates());
        for (PassiveAbility passive : activePassives(user)) {
            outcome.updates().forEach(update -> updates.addAll(passive.afterUse(user, update)));
        }
        return new EventOutcome(true, null, updates);
    }

    /** The view of this game given to the abilities. */
    private final class Context implements AbilityContext {

        @Override
        public Phase phase() {
            return phase;
        }

        @Override
        public int day() {
            return day;
        }

        @Override
        public Optional<Player> player(PlayerId playerId) {
            return Game.this.player(playerId);
        }

        @Override
        public Optional<String> positionOf(PlayerId playerId) {
            return mapState.positionOf(playerId);
        }

        @Override
        public List<String> placesWithOccupancy(int occupancy) {
            return mapState.graph().nodes().stream()
                    .map(MapNode::name)
                    .filter(place -> mapState.occupancy(place) == occupancy)
                    .toList();
        }

        @Override
        public void castVote(PlayerId voter, PlayerId target) {
            dayVote.cast(voter, target);
        }

        @Override
        public boolean mark(PlayerId marker, PlayerId target) {
            return nightMarks.mark(marker, target);
        }

        @Override
        public void protect(PlayerId protector, PlayerId target) {
            protections.put(Objects.requireNonNull(protector, "protector"), Objects.requireNonNull(target, "target"));
            lastProtections.put(protector, Map.entry(day, target));
        }

        @Override
        public Optional<PlayerId> protectedTheDayBefore(PlayerId protector) {
            return Optional.ofNullable(lastProtections.get(protector))
                    .filter(last -> last.getKey() == day - 1)
                    .map(Map.Entry::getValue);
        }

        @Override
        public boolean isFull(String place) {
            return mapState.isFull(place);
        }

        @Override
        public List<GameUpdate> kill(PlayerId killer, PlayerId victim, DeathCause cause) {
            Player player = players.get(victim);
            if (player == null || !player.isAlive()) {
                throw new IllegalArgumentException("player " + victim + " is not a living player");
            }
            return die(player, killer, cause);
        }

        @Override
        public Optional<Corpse> corpseOf(PlayerId player) {
            return Optional.ofNullable(corpses.get(player));
        }

        @Override
        public GameUpdate revive(PlayerId reviver, PlayerId playerId) {
            Corpse corpse = corpses.get(playerId);
            if (corpse == null) {
                throw new IllegalArgumentException("player " + playerId + " has no corpse");
            }
            mapState.add(playerId, corpse.place());
            players.get(playerId).revive();
            corpses.remove(playerId);
            return new GameUpdate.PlayerRevived(reviver, playerId, corpse.place());
        }
    }

    /**
     * Kills a player: they leave the map, their ballot, marks and protection (and those against them)
     * are dropped, so that nothing of it counts again if they come back to life, and they leave a
     * corpse on their place if the cause leaves one.
     */
    private List<GameUpdate> die(Player victim, PlayerId killer, DeathCause cause) {
        Optional<String> place = mapState.positionOf(victim.id());
        victim.kill();
        mapState.remove(victim.id());
        dayVote.forget(victim.id());
        nightMarks.forget(victim.id());
        protections.remove(victim.id());
        List<GameUpdate> updates = new ArrayList<>();
        updates.add(new GameUpdate.PlayerKilled(victim.id(), killer, cause));
        if (cause.leavesCorpse() && place.isPresent()) {
            corpses.put(victim.id(), new Corpse(victim.id(), place.get(), time()));
            updates.add(new GameUpdate.CorpseAppeared(victim.id(), place.get()));
        }
        return updates;
    }

    /**
     * Once over, the game stays over: the winner never changes. The winners of a team are all its
     * players, dead or alive; a {@link Team#SOLO} player wins alone.
     */
    private void evaluateEnd() {
        if (isOver()) {
            return;
        }
        Set<Object> aliveSides = new HashSet<>();
        Player survivor = null;
        for (Player player : players.values()) {
            if (player.isAlive()) {
                aliveSides.add(player.team().isSolo() ? player.id() : player.team());
                survivor = player;
            }
        }
        // Players die one at a time, so the last side standing always keeps a living player.
        if (aliveSides.size() != 1) {
            return;
        }
        Team winningTeam = survivor.team();
        List<PlayerId> winners = winningTeam.isSolo()
                ? List.of(survivor.id())
                : players.values().stream().filter(player -> player.team() == winningTeam).map(Player::id).toList();
        result = new GameResult(id(), winningTeam, winners);
    }
}
