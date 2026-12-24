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
import com.lgw.core.game.event.SendCoupleMessageEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.game.ability.AbilityContext;
import com.lgw.core.game.ability.AbilityRules;
import com.lgw.core.game.ability.AbilityTarget;
import com.lgw.core.game.ability.ActiveAbility;
import com.lgw.core.game.ability.PassiveAbility;
import com.lgw.core.game.ability.VoteAbility;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.map.MapNode;
import com.lgw.core.map.MapState;
import com.lgw.core.role.Ability;
import com.lgw.core.role.AbilityGrant;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
 * but every {@link Team#SOLO} player is a side of their own, and every {@link Couple} too), or nobody is
 * alive any more (a draw): this is checked before and after every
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
 * unless a living bodyguard {@link Ability#PROTECT protected} them during the day, or is infected instead
 * if a living infect father {@link Ability#INFECT armed} an infection; the deaths scheduled for dawn
 * ({@link Ability#DEVOUR}, {@link Ability#GUESS}) happen at the same moment. When a lover of a couple
 * dies, the other lover dies at once.
 */
public final class Game {

    /** First day with a vote: there is no vote on day 1. */
    public static final int FIRST_VOTE_DAY = VoteAbility.FIRST_VOTE_DAY;

    /** Longest message on the chat of a couple, in characters. */
    public static final int MAX_COUPLE_MESSAGE_LENGTH = 500;

    /** A death scheduled for the end of the current night. */
    private record DawnKill(PlayerId killer, PlayerId victim, DeathCause cause) {
    }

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
    /** Deaths scheduled for the end of the current night, by killer, in scheduling order. */
    private final Map<PlayerId, DawnKill> dawnKills = new LinkedHashMap<>();
    /** Infect fathers who armed an infection for the current night. */
    private final Set<PlayerId> infectors = new LinkedHashSet<>();
    /** When each dead player died. */
    private final Map<PlayerId, GameTime> deathTimes = new HashMap<>();
    /** Couples of the game, by formation order (couple {@code n} at index {@code n - 1}). */
    private final List<Couple> couples = new ArrayList<>();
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
     * @return every couple of the game (broken ones included), in formation order
     */
    public List<Couple> couples() {
        return List.copyOf(couples);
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
     * player dies (unless protected, or infected instead), with the victims scheduled for dawn. If a
     * death ends the game, the next phase does not start. Otherwise the passive abilities are told that
     * the new phase started (e.g. {@link Ability#NIGHT_SPEED}), and the corpses lying there for one day
     * disappear.
     *
     * @return what changed (vote result, deaths, corpses, phase change, corpses removed, announcements
     *         of the new phase), or nothing if the game is over
     */
    public List<GameUpdate> advancePhase() {
        evaluateEnd();
        if (isOver()) {
            return List.of();
        }
        List<GameUpdate> updates = new ArrayList<>();
        if (phase == Phase.NIGHT) {
            updates.addAll(closeNight());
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
        List<GameUpdate> announcements = startPhase();
        evaluateEnd();
        updates.add(new GameUpdate.PhaseChanged(phase, day));
        updates.addAll(removeExpiredCorpses());
        updates.addAll(announcements);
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
     * Tells the passive abilities that the new phase started: every player holding one, dead or alive,
     * revoked or not, so that a temporary effect is always undone as it was done. Then the passive
     * abilities of the living players may announce something.
     *
     * @return the announcements
     */
    private List<GameUpdate> startPhase() {
        for (Player player : players.values()) {
            for (AbilityGrant grant : player.abilities()) {
                AbilityRules.passive(grant.ability()).ifPresent(passive -> passive.onPhaseStarted(player, phase));
            }
        }
        List<GameUpdate> announcements = new ArrayList<>();
        for (Player player : players.values()) {
            if (player.isAlive()) {
                activePassives(player).forEach(passive ->
                        announcements.addAll(passive.afterPhaseStarted(player, phase, context)));
            }
        }
        return announcements;
    }

    /**
     * @return the passive abilities of a player that still apply (not revoked), role ones first
     */
    private static List<PassiveAbility> activePassives(Player player) {
        return player.abilities().stream()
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
     * Only the marks of living markers on living players count. The passive abilities of the living
     * players learn the marks first. The victim survives if a living bodyguard protects them; otherwise
     * they are infected if a living infect father armed an infection, or die. The deaths scheduled for
     * dawn by living killers happen next (all victims are chosen before anyone dies, so a killer who dies
     * this dawn still kills). Marks, protections, infections and scheduled deaths are then cleared.
     */
    private List<GameUpdate> closeNight() {
        Map<PlayerId, List<PlayerId>> marks = marks();
        Optional<PlayerId> victim = NightMarks.mostMarked(marks, random);
        boolean saved = victim.isPresent() && isProtected(victim.get());
        boolean infection = infectors.stream().anyMatch(this::isAlive);
        List<DawnKill> scheduled = dawnKills.values().stream().filter(kill -> isAlive(kill.killer())).toList();
        nightMarks.clear();
        protections.clear();
        dawnKills.clear();
        infectors.clear();
        List<GameUpdate> updates = new ArrayList<>();
        for (Player player : players.values()) {
            if (player.isAlive()) {
                activePassives(player).forEach(passive -> updates.addAll(passive.onNightEnded(player, marks)));
            }
        }
        if (victim.isPresent() && !saved) {
            Player target = players.get(victim.get());
            updates.addAll(infection ? infect(target) : die(target, null, DeathCause.WEREWOLVES));
        }
        for (DawnKill kill : scheduled) {
            Player target = players.get(kill.victim());
            if (target.isAlive()) {
                updates.addAll(die(target, kill.killer(), kill.cause()));
            }
        }
        return updates;
    }

    /**
     * The player gains what a werewolf does: mark, and move faster from the next night. They join the
     * werewolf team, unless they are in a couple: a member of a couple never changes team, they still win
     * with their couple only (and get back their own team, not the werewolves, if it breaks).
     */
    private List<GameUpdate> infect(Player player) {
        if (player.couple().isEmpty()) {
            player.changeTeam(Team.WEREWOLF);
        }
        StandardRoles.WEREWOLF_ABILITIES.forEach(player::gain);
        return List.of(new GameUpdate.PlayerInfected(player.id()), new GameUpdate.InfectionAnnounced());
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
            case SendCoupleMessageEvent message -> applyCoupleMessage(message);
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
        Ability ability = use.ability();
        Optional<ActiveAbility> rule = AbilityRules.active(ability);
        if (!user.isAlive() && !rule.map(ActiveAbility::usableWhenDead).orElse(false)) {
            return EventOutcome.rejected("player " + use.user() + " is dead");
        }
        Optional<AbilityGrant> grant = user.grant(ability);
        if (grant.isEmpty()) {
            return EventOutcome.rejected("role " + user.role().name() + " cannot use " + ability);
        }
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
        AbilityTarget target = new AbilityTarget(use.target(), use.secondTarget(), use.role());
        EventOutcome outcome = rule.get().use(context, user, target);
        if (!outcome.accepted()) {
            return outcome;
        }
        user.recordUse(ability, now);
        List<GameUpdate> updates = new ArrayList<>(outcome.updates());
        if (user.isAlive()) {
            for (PassiveAbility passive : activePassives(user)) {
                outcome.updates().forEach(update -> updates.addAll(passive.afterUse(user, update)));
            }
        }
        return new EventOutcome(true, null, updates);
    }

    private EventOutcome applyCoupleMessage(SendCoupleMessageEvent message) {
        Player sender = players.get(message.sender());
        if (sender == null) {
            return EventOutcome.rejected("unknown player: " + message.sender());
        }
        if (!sender.isAlive()) {
            return EventOutcome.rejected("player " + message.sender() + " is dead");
        }
        Optional<Couple> couple = sender.couple().filter(c -> !c.isBroken() && c.isLover(sender.id()));
        if (couple.isEmpty()) {
            return EventOutcome.rejected("player " + message.sender() + " is not a lover of a couple");
        }
        String text = message.text();
        if (text.isBlank()) {
            return EventOutcome.rejected("message is empty");
        }
        if (text.length() > MAX_COUPLE_MESSAGE_LENGTH) {
            return EventOutcome.rejected("message is too long (at most " + MAX_COUPLE_MESSAGE_LENGTH + " characters)");
        }
        return EventOutcome.applied(new GameUpdate.CoupleMessage(couple.get().number(), sender.id(),
                couple.get().partnerOf(sender.id()), text));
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
        public List<PlayerId> playersOn(String place) {
            return players.keySet().stream()
                    .filter(player -> mapState.positionOf(player).filter(place::equals).isPresent())
                    .toList();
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
            Player player = players.get(playerId);
            player.revive();
            // The couple of a dead lover is broken: back to life, they are back in their own team.
            if (player.couple().filter(Couple::isBroken).isPresent()) {
                player.leaveCouple();
            }
            corpses.remove(playerId);
            deathTimes.remove(playerId);
            return new GameUpdate.PlayerRevived(reviver, playerId, corpse.place());
        }

        @Override
        public void scheduleDawnKill(PlayerId killer, PlayerId victim, DeathCause cause) {
            dawnKills.put(Objects.requireNonNull(killer, "killer"), new DawnKill(killer,
                    Objects.requireNonNull(victim, "victim"), Objects.requireNonNull(cause, "cause")));
        }

        @Override
        public void armInfection(PlayerId infector) {
            infectors.add(Objects.requireNonNull(infector, "infector"));
        }

        @Override
        public Optional<GameTime> deathTimeOf(PlayerId player) {
            return Optional.ofNullable(deathTimes.get(player));
        }

        @Override
        public List<GameUpdate> formCouple(PlayerId matchmaker, PlayerId firstLover, PlayerId secondLover) {
            Couple couple = new Couple(couples.size() + 1, firstLover, secondLover);
            Player first = players.get(firstLover);
            Player second = players.get(secondLover);
            first.enterCouple(couple);
            second.enterCouple(couple);
            couples.add(couple);
            List<GameUpdate> updates = new ArrayList<>();
            updates.add(new GameUpdate.CoupleFormed(couple.number(), firstLover, secondLover));
            updates.add(new GameUpdate.CoupleFormed(couple.number(), secondLover, firstLover));
            Player cupid = players.get(matchmaker);
            if (cupid.couple().isEmpty()) {
                couple.join(matchmaker);
                cupid.enterCouple(couple);
                updates.add(new GameUpdate.CoupleJoined(couple.number(), matchmaker, couple.lovers()));
            }
            return updates;
        }
    }

    /**
     * Kills a player: they leave the map, their ballot, marks, protection, scheduled death and infection
     * (and those against them) are dropped, so that nothing of it counts again if they come back to life,
     * and they leave a corpse on their place if the cause leaves one. They are told about the abilities
     * they may still use once dead. If they were a lover, their couple breaks: the other lover dies too
     * and the other members go back to their own team.
     */
    private List<GameUpdate> die(Player victim, PlayerId killer, DeathCause cause) {
        Optional<String> place = mapState.positionOf(victim.id());
        victim.kill();
        mapState.remove(victim.id());
        dayVote.forget(victim.id());
        nightMarks.forget(victim.id());
        protections.remove(victim.id());
        dawnKills.remove(victim.id());
        dawnKills.values().removeIf(kill -> kill.victim().equals(victim.id()));
        infectors.remove(victim.id());
        deathTimes.put(victim.id(), time());
        List<GameUpdate> updates = new ArrayList<>();
        updates.add(new GameUpdate.PlayerKilled(victim.id(), killer, cause));
        if (cause.leavesCorpse() && place.isPresent()) {
            corpses.put(victim.id(), new Corpse(victim.id(), place.get(), time()));
            updates.add(new GameUpdate.CorpseAppeared(victim.id(), place.get()));
        }
        updates.addAll(deathAbilities(victim));
        victim.couple()
                .filter(couple -> !couple.isBroken() && couple.isLover(victim.id()))
                .ifPresent(couple -> updates.addAll(breakUp(couple, victim.id())));
        return updates;
    }

    /**
     * @return the abilities usable when dead that the dead player holds (not revoked) and may still use
     */
    private List<GameUpdate> deathAbilities(Player dead) {
        GameTime now = time();
        return dead.abilities().stream()
                .filter(grant -> dead.hasAbility(grant.ability()))
                .filter(grant -> AbilityRules.active(grant.ability())
                        .filter(ActiveAbility::usableWhenDead).isPresent())
                .filter(grant -> grant.limit().allows(dead.usesOf(grant.ability()), now))
                .<GameUpdate>map(grant -> new GameUpdate.DeathAbilityAvailable(dead.id(), grant.ability()))
                .toList();
    }

    /**
     * A lover died: the couple breaks, the other lover dies of grief, and the other members go back to
     * their own team (dead or alive).
     */
    private List<GameUpdate> breakUp(Couple couple, PlayerId deadLover) {
        List<PlayerId> released = couple.breakUp();
        List<GameUpdate> updates = new ArrayList<>();
        Player partner = players.get(couple.partnerOf(deadLover));
        if (partner.isAlive()) {
            updates.addAll(die(partner, null, DeathCause.LOVE));
        }
        for (PlayerId memberId : released) {
            Player member = players.get(memberId);
            member.leaveCouple();
            updates.add(new GameUpdate.CoupleLeft(couple.number(), memberId, member.team()));
        }
        return updates;
    }

    /**
     * Once over, the game stays over: the winner never changes. The winners of a team are all its
     * players, dead or alive; a {@link Team#SOLO} player wins alone; the winners of a couple are its
     * members, dead or alive. When nobody is alive any more (several players died at once), the game ends
     * in a draw: no winning team, no winner.
     */
    private void evaluateEnd() {
        if (isOver()) {
            return;
        }
        Set<Object> aliveSides = new HashSet<>();
        Player survivor = null;
        for (Player player : players.values()) {
            if (player.isAlive()) {
                aliveSides.add(sideOf(player));
                survivor = player;
            }
        }
        if (aliveSides.isEmpty()) {
            result = new GameResult(id(), null, List.of());
            return;
        }
        if (aliveSides.size() != 1) {
            return;
        }
        Team winningTeam = survivor.team();
        List<PlayerId> winners = switch (winningTeam) {
            case SOLO -> List.of(survivor.id());
            case COUPLE -> survivor.couple().orElseThrow().members();
            default -> players.values().stream()
                    .filter(player -> player.team() == winningTeam)
                    .map(Player::id)
                    .toList();
        };
        result = new GameResult(id(), winningTeam, winners);
    }

    /**
     * @return what the player plays for: their team, themselves for {@link Team#SOLO}, their couple for
     *         {@link Team#COUPLE}
     */
    private static Object sideOf(Player player) {
        return switch (player.team()) {
            case SOLO -> player.id();
            case COUPLE -> player.couple().orElseThrow();
            default -> player.team();
        };
    }
}
