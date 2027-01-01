package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.BreakTieEvent;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.NameSuccessorEvent;
import com.lgw.core.game.event.RemoveCorpseEvent;
import com.lgw.core.game.event.SendCoupleMessageEvent;
import com.lgw.core.game.event.SkipPhaseEvent;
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
import com.lgw.core.role.AbilityPackage;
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
 * <p>It applies the events and runs the phases, and leaves the rest to its helpers: {@link DayVote} (ballots),
 * {@link NightState} (what the night decides), {@link DeathResolver} (deaths and their consequences) and
 * {@link VictoryRules} (who wins).
 *
 * <p>Not thread-safe: a game is owned by exactly one {@link com.lgw.core.session.GameSession} thread.
 * The game starts on day 1, during the day, and alternates day and night ({@link #advancePhase()},
 * driven by the session, or at once when every living player {@linkplain SkipPhaseEvent votes to skip} the
 * phase). It is over as soon as only one side has living players (a side is a team,
 * but every {@link Team#SOLO} player is a side of their own, and every {@link Couple} too), or nobody is
 * alive any more (a draw): this is checked before and after every
 * event and every phase change, so a change of team made outside an event is taken into account at the
 * next one. Every living player stands on a place of the map; dead players leave the map, and most
 * deaths leave a {@link Corpse} on the place for one day ({@link DeathCause#leavesCorpse()}). A player may move at most {@linkplain Player#speed() speed} times per phase,
 * and at most once every {@linkplain GameSetup#moveCooldown() move cooldown}. Abilities are limited by the
 * {@link com.lgw.core.role.UsageLimit} their role grants them with; what each ability does is defined by
 * its {@link AbilityRules rule}, and the game calls the hooks of the {@link PassiveAbility passive} ones.
 * During each day, the players able to {@link Ability#VOTE} vote in secret; when the day
 * ends, the votes are revealed and the most voted player is eliminated (unless a passive ability, such
 * as {@link Ability#VILLAGE_IDIOT}, saves them). During each night the werewolves {@link Ability#MARK}
 * players on their place; when the night ends, the most marked player dies (drawn at random on a tie),
 * unless a living bodyguard {@link Ability#PROTECT protected} them during the day, or is infected instead
 * if a living infect father {@link Ability#INFECT armed} an infection; the deaths scheduled for dawn
 * ({@link Ability#DEVOUR}, {@link Ability#GUESS}) happen at the same moment. When a lover of a couple
 * dies, the other lover dies at once.
 *
 * <p>The vote of day 1 elects the <b>mayor</b> instead of eliminating a player. When a later vote is tied, the living
 * mayor chooses among the most voted players ({@link BreakTieEvent}): the day goes on for {@link #TIE_BREAK_DURATION}
 * at most, then ends without elimination. Once the mayor is dead and their corpse is gone, they name their successor
 * ({@link NameSuccessorEvent}), or a living player is drawn at random after {@link #SUCCESSION_DURATION}
 * ({@link #drawSuccessor()}); until then, nobody breaks the ties.
 */
public final class Game {

    /** First day whose vote eliminates a player: the vote of day 1 elects the mayor. */
    public static final int FIRST_VOTE_DAY = VoteAbility.FIRST_VOTE_DAY;

    /** Longest time the mayor has to break a tie (a phase, if it is shorter). */
    public static final Duration TIE_BREAK_DURATION = Duration.ofSeconds(30);

    /** Time the dead mayor has to name their successor, whatever the phase: one is then drawn at random. */
    public static final Duration SUCCESSION_DURATION = Duration.ofSeconds(30);

    /** Every that many days, at daybreak, every place gains a seat: a group cannot block a place for ever. */
    public static final int DAYS_BETWEEN_ENLARGEMENTS = 2;

    /** Longest message on the chat of a couple, in characters. */
    public static final int MAX_COUPLE_MESSAGE_LENGTH = 500;

    private final GameSetup setup;
    private final MapState mapState;
    private final InstantSource clock;
    private final Map<PlayerId, Player> players = new LinkedHashMap<>();
    private final Map<PlayerId, Instant> lastMoves = new HashMap<>();
    private final RandomGenerator random;
    private final DayVote dayVote = new DayVote();
    private final NightState night = new NightState();
    private final DeathResolver deaths;
    /** Couples of the game, by formation order (couple {@code n} at index {@code n - 1}). */
    private final List<Couple> couples = new ArrayList<>();
    /** Who wants to skip the current phase. A dead player stays in it (without counting): they may be revived. */
    private final Set<PlayerId> skipVotes = new HashSet<>();
    private final AbilityContext context = new Context();
    private Phase phase = Phase.DAY;
    private int day = 1;
    private GameResult result;
    /** The mayor, still them once dead until they name their successor; {@code null} if nobody was elected. */
    private PlayerId mayor;
    /** Whether the dead mayor may name their successor. */
    private boolean successionOpen;
    /** The tied vote the mayor has to settle, {@code null} most of the time. */
    private Tie tie;

    /** The counted votes of a day, and its most voted players. */
    private record Tie(Map<PlayerId, Integer> votes, List<PlayerId> tied) {
    }

    /**
     * @param setup roles, map, starting places, phase duration and move cooldown
     * @param clock  time source of the movement cooldown
     * @param random draws the victim of the werewolves among the most marked players on a tie (and so the mayor), where
     *               a teleported player lands, and the random couple
     */
    public Game(GameSetup setup, InstantSource clock, RandomGenerator random) {
        this.setup = Objects.requireNonNull(setup, "setup");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.random = Objects.requireNonNull(random, "random");
        setup.roles().forEach((playerId, role) -> players.put(playerId, new Player(playerId, role)));
        this.mapState = new MapState(setup.map().graph(), setup.positions());
        this.deaths = new DeathResolver(players, mapState, dayVote, night);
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
     * @return how long the current phase lasts from its last change: shorter while the mayor breaks a tie
     */
    public Duration currentPhaseDuration() {
        return isTieBreak() && TIE_BREAK_DURATION.compareTo(phaseDuration()) < 0 ? TIE_BREAK_DURATION : phaseDuration();
    }

    /**
     * @return whether the vote of the day is over and tied, waiting for the choice of the mayor
     */
    public boolean isTieBreak() {
        return tie != null;
    }

    /**
     * @return whether the dead mayor may name their successor now
     */
    public boolean isSuccessionOpen() {
        return successionOpen;
    }

    /**
     * The dead mayor did not name their successor in time: a living player becomes mayor, drawn at random.
     *
     * @return the new mayor, or nothing if no successor is awaited or the game is over
     */
    public List<GameUpdate> drawSuccessor() {
        if (!successionOpen || isOver()) {
            return List.of();
        }
        List<PlayerId> living = players.values().stream().filter(Player::isAlive).map(Player::id).toList();
        return living.isEmpty() ? List.of() : List.of(succeed(living.get(random.nextInt(living.size())), true));
    }

    /**
     * Draws the random couple of the game, if its setup asks for one: two different players, whatever their roles,
     * become lovers. To call once, when the game starts.
     *
     * @return the couple formed, told to each lover; nothing if the game has no random couple, or already has it
     */
    public List<GameUpdate> drawCouple() {
        if (!setup.randomCouple() || !couples.isEmpty() || isOver()) {
            return List.of();
        }
        List<PlayerId> candidates = new ArrayList<>(playerIds());
        PlayerId first = candidates.remove(random.nextInt(candidates.size()));
        PlayerId second = candidates.get(random.nextInt(candidates.size()));
        return bindLovers(first, second);
    }

    /** Makes two players the lovers of a new couple, the last of {@link #couples}. */
    private List<GameUpdate> bindLovers(PlayerId first, PlayerId second) {
        Couple couple = new Couple(couples.size() + 1, first, second);
        players.get(first).enterCouple(couple);
        players.get(second).enterCouple(couple);
        couples.add(couple);
        return List.of(new GameUpdate.CoupleFormed(couple.number(), first, second),
                new GameUpdate.CoupleFormed(couple.number(), second, first));
    }

    private GameUpdate succeed(PlayerId successor, boolean random) {
        PlayerId previous = mayor;
        mayor = successor;
        successionOpen = false;
        return new GameUpdate.MayorNamed(previous, successor, random);
    }

    /**
     * @return the mayor, dead or alive; empty before the election, or if nobody was elected
     */
    public Optional<PlayerId> mayor() {
        return Optional.ofNullable(mayor);
    }

    /**
     * @return minimum delay between two moves of the same player
     */
    public Duration moveCooldown() {
        return setup.moveCooldown();
    }

    /**
     * @return roles, teams, speeds and starting places, phase at the start
     */
    public GameStart start() {
        return new GameStart(id(), map().name(), setup.roles(), teams(), speeds(), setup.positions(), Phase.DAY, 1,
                phaseDuration(), moveCooldown());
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
        return Collections.unmodifiableMap(night.marksByTarget(this::isAlive, playerIds()));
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
        return deaths.corpses();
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
     * vote is counted first: on day 1 it elects the mayor; later, the result is revealed and the most
     * voted player is eliminated (or saved by a passive ability). On a tie, the phase does not change yet if the mayor
     * is alive: they have to choose, and the next call ends the day without elimination. When a night ends, the most marked
     * player dies (unless protected, or infected instead), with the victims scheduled for dawn. If a
     * death ends the game, the next phase does not start. Otherwise the passive abilities are told that
     * the new phase started (e.g. {@link Ability#NIGHT_SPEED}), and the corpses lying there for one day
     * disappear. Every {@value #DAYS_BETWEEN_ENLARGEMENTS} days (day 3, 5, 7...), every place gains a seat.
     *
     * @return what changed (vote result, deaths, corpses, phase change, larger places, corpses removed, announcements
     *         of the new phase), or nothing if the game is over
     */
    public List<GameUpdate> advancePhase() {
        return advancePhase(null);
    }

    /** @param chosen who the mayor eliminates when they break a tie, otherwise {@code null} */
    private List<GameUpdate> advancePhase(PlayerId chosen) {
        evaluateEnd();
        if (isOver()) {
            return List.of();
        }
        List<GameUpdate> updates = new ArrayList<>();
        if (phase == Phase.NIGHT) {
            updates.addAll(closeNight());
        } else if (day < FIRST_VOTE_DAY) {
            updates.add(closeElection());
        } else if (tie != null) {
            Map<PlayerId, Integer> votes = tie.votes();
            tie = null;
            updates.addAll(closeVote(votes, chosen));
        } else {
            Map<PlayerId, Integer> votes = countVotes();
            List<PlayerId> leaders = Tally.leaders(votes);
            if (leaders.size() > 1 && isAlive(mayor)) {
                tie = new Tie(votes, leaders);
                skipVotes.clear();
                return List.of(new GameUpdate.TieBreakStarted(mayor, leaders, currentPhaseDuration()));
            }
            updates.addAll(closeVote(votes, leaders.size() == 1 ? leaders.getFirst() : null));
        }
        evaluateEnd();
        if (isOver()) {
            return List.copyOf(updates);
        }
        skipVotes.clear();
        phase = phase.next();
        if (phase == Phase.DAY) {
            day++;
        }
        List<GameUpdate> announcements = startPhase();
        evaluateEnd();
        updates.add(new GameUpdate.PhaseChanged(phase, day));
        if (phase == Phase.DAY && (day - 1) % DAYS_BETWEEN_ENLARGEMENTS == 0) {
            updates.add(new GameUpdate.PlacesEnlarged(mapState.enlarge()));
        }
        updates.addAll(deaths.removeExpiredCorpses(time()));
        updates.addAll(announcements);
        if (!isOver()) {
            updates.addAll(openSuccession());
        }
        return List.copyOf(updates);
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
    private Map<PlayerId, Integer> countVotes() {
        Map<PlayerId, Integer> votes = dayVote.count(this::isAlive, playerIds());
        dayVote.clear();
        return votes;
    }

    /** The most voted player becomes mayor, drawn at random on a tie; nobody does without votes. */
    private GameUpdate closeElection() {
        Map<PlayerId, Integer> votes = countVotes();
        List<PlayerId> leaders = Tally.leaders(votes);
        if (!leaders.isEmpty()) {
            mayor = leaders.size() == 1 ? leaders.getFirst() : leaders.get(random.nextInt(leaders.size()));
        }
        return new GameUpdate.MayorElected(votes, mayor);
    }

    /** @param eliminated {@code null} if nobody is */
    private List<GameUpdate> closeVote(Map<PlayerId, Integer> votes, PlayerId eliminated) {
        List<GameUpdate> updates = new ArrayList<>();
        updates.add(new GameUpdate.VoteResult(day, votes, eliminated));
        if (eliminated != null) {
            updates.addAll(eliminate(players.get(eliminated)));
        }
        return updates;
    }

    /** Tells the mayor, once, that they may name their successor: they are dead, and no corpse can bring them back. */
    private List<GameUpdate> openSuccession() {
        if (mayor == null || successionOpen || isAlive(mayor) || deaths.corpseOf(mayor).isPresent()) {
            return List.of();
        }
        successionOpen = true;
        return List.of(new GameUpdate.SuccessionOpened(mayor, SUCCESSION_DURATION));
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
        NightState.Outcome outcome = night.close(this::isAlive, playerIds(), random);
        List<GameUpdate> updates = new ArrayList<>();
        for (Player player : players.values()) {
            if (player.isAlive()) {
                activePassives(player).forEach(passive ->
                        updates.addAll(passive.onNightEnded(player, outcome.marks())));
            }
        }
        outcome.victim().map(players::get).ifPresent(victim -> updates.addAll(
                outcome.infection() ? infect(victim) : die(victim, null, DeathCause.WEREWOLVES)));
        for (NightState.DawnKill kill : outcome.dawnKills()) {
            Player target = players.get(kill.victim());
            if (target.isAlive()) {
                updates.addAll(die(target, kill.killer(), kill.cause()));
            }
        }
        return updates;
    }

    /**
     * The player joins the werewolf team (as their own team, if they are in a couple: they still win with the
     * couple, and with the werewolf team once it breaks), is known as infected, and is a werewolf from now
     * on ({@link AbilityPackage#WEREWOLF}): they mark, and move faster from the next night.
     */
    private List<GameUpdate> infect(Player player) {
        player.changeTeam(Team.WEREWOLF);
        player.markInfected();
        player.gain(AbilityPackage.WEREWOLF);
        return List.of(new GameUpdate.PlayerInfected(player.id()), new GameUpdate.InfectionAnnounced());
    }

    private boolean isAlive(PlayerId playerId) {
        Player player = players.get(playerId);
        return player != null && player.isAlive();
    }

    /**
     * Checks the event against the rules and applies it if it is valid. If every living player then wants to skip the
     * phase (the last one voted, or the last one who did not died), it ends at once, as in {@link #advancePhase()}. So does
     * a tie break when the mayor, or every tied player, dies.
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
            case SkipPhaseEvent vote -> applySkipVote(vote);
            case BreakTieEvent choice -> applyTieBreak(choice);
            case NameSuccessorEvent choice -> applySuccession(choice);
            case RemoveCorpseEvent removal -> applyCorpseRemoval(removal);
        };
        evaluateEnd();
        if (!outcome.accepted() || isOver()) {
            return outcome;
        }
        List<GameUpdate> updates = new ArrayList<>(outcome.updates());
        updates.addAll(openSuccession());
        if (everyoneSkips() || (tie != null && (!isAlive(mayor) || tie.tied().stream().noneMatch(this::isAlive)))) {
            updates.addAll(advancePhase());
        }
        return EventOutcome.applied(updates);
    }

    /** Whether every living player voted to skip the current phase. */
    private boolean everyoneSkips() {
        return players.values().stream().filter(Player::isAlive).map(Player::id).allMatch(skipVotes::contains);
    }

    private EventOutcome applySkipVote(SkipPhaseEvent vote) {
        Player player = players.get(vote.player());
        if (player == null) {
            return EventOutcome.rejected("unknown player: " + vote.player());
        }
        if (!player.isAlive()) {
            return EventOutcome.rejected("player " + vote.player() + " is dead");
        }
        if (vote.skip()) {
            skipVotes.add(player.id());
        } else {
            skipVotes.remove(player.id());
        }
        return EventOutcome.applied(new GameUpdate.PhaseSkipVoted(player.id(), vote.skip()));
    }

    private EventOutcome applyTieBreak(BreakTieEvent choice) {
        if (tie == null) {
            return EventOutcome.rejected("there is no tie to break");
        }
        if (!choice.mayor().equals(mayor)) {
            return EventOutcome.rejected("player " + choice.mayor() + " is not the mayor");
        }
        if (!tie.tied().contains(choice.target())) {
            return EventOutcome.rejected("player " + choice.target() + " is not one of the most voted players");
        }
        if (!isAlive(choice.target())) {
            return EventOutcome.rejected("player " + choice.target() + " is already dead");
        }
        return EventOutcome.applied(advancePhase(choice.target()));
    }

    private EventOutcome applySuccession(NameSuccessorEvent choice) {
        if (!choice.mayor().equals(mayor)) {
            return EventOutcome.rejected("player " + choice.mayor() + " is not the mayor");
        }
        if (!successionOpen) {
            return EventOutcome.rejected("the mayor names a successor once dead, when their corpse is gone");
        }
        if (!players.containsKey(choice.successor())) {
            return EventOutcome.rejected("unknown player: " + choice.successor());
        }
        if (!isAlive(choice.successor())) {
            return EventOutcome.rejected("player " + choice.successor() + " is dead");
        }
        return EventOutcome.applied(succeed(choice.successor(), false));
    }

    private EventOutcome applyCorpseRemoval(RemoveCorpseEvent removal) {
        if (deaths.corpseOf(removal.player()).isEmpty()) {
            return EventOutcome.rejected("player " + removal.player() + " has no corpse");
        }
        return EventOutcome.applied(deaths.removeCorpse(removal.player()));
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
        GameTime time = time();
        if (player.movesDuring(time) >= player.speed()) {
            return EventOutcome.rejected("player " + player.id() + " has no move left this phase (speed: "
                    + player.speed() + ")");
        }
        Instant now = clock.instant();
        Instant last = lastMoves.get(player.id());
        if (last != null) {
            Duration wait = Duration.between(now, last.plus(moveCooldown()));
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
        if (ability == Ability.VOTE && tie != null) {
            return EventOutcome.rejected("the vote is over: the mayor breaks the tie");
        }
        GameTime now = time();
        if (!grant.get().limit().allows(user.usesOf(ability), now)) {
            return EventOutcome.rejected(ability + " already used (limit: " + grant.get().limit().description() + ")");
        }
        AbilityTarget target = new AbilityTarget(use.target(), use.secondTarget(), use.role(), use.place());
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
        return EventOutcome.applied(updates);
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
        public Map<String, Integer> occupancies() {
            Map<String, Integer> counts = new LinkedHashMap<>();
            mapState.graph().nodes().forEach(node -> counts.put(node.name(), mapState.occupancy(node.name())));
            return counts;
        }

        @Override
        public void castVote(PlayerId voter, PlayerId target) {
            dayVote.cast(voter, target);
        }

        @Override
        public boolean mark(PlayerId marker, PlayerId target) {
            return night.mark(marker, target);
        }

        @Override
        public void protect(PlayerId protector, PlayerId target) {
            night.protect(protector, target, day);
        }

        @Override
        public Optional<PlayerId> protectedTheDayBefore(PlayerId protector) {
            return night.protectedOn(protector, day - 1);
        }

        @Override
        public boolean isFull(String place) {
            return mapState.isFull(place);
        }

        @Override
        public Optional<String> teleport(PlayerId playerId) {
            String from = mapState.positionOf(playerId).orElseThrow();
            List<String> destinations = mapState.graph().nodes().stream()
                    .map(MapNode::name)
                    .filter(place -> !place.equals(from) && !mapState.isFull(place))
                    .toList();
            if (destinations.isEmpty()) {
                return Optional.empty();
            }
            String destination = destinations.get(random.nextInt(destinations.size()));
            mapState.move(playerId, destination);
            return Optional.of(destination);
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
            return deaths.corpseOf(player);
        }

        @Override
        public GameUpdate revive(PlayerId reviver, PlayerId playerId) {
            return deaths.revive(reviver, playerId);
        }

        @Override
        public void scheduleDawnKill(PlayerId killer, PlayerId victim, DeathCause cause) {
            night.scheduleDawnKill(new NightState.DawnKill(killer, victim, cause));
        }

        @Override
        public void armInfection(PlayerId infector) {
            night.armInfection(infector);
        }

        @Override
        public Optional<GameTime> deathTimeOf(PlayerId player) {
            return deaths.deathTimeOf(player);
        }

        @Override
        public List<GameUpdate> formCouple(PlayerId matchmaker, PlayerId firstLover, PlayerId secondLover) {
            List<GameUpdate> updates = new ArrayList<>(bindLovers(firstLover, secondLover));
            Couple couple = couples.getLast();
            Player cupid = players.get(matchmaker);
            // The cupid does not play alone any more: with the couple, then for the village once it is broken.
            if (cupid.ownTeam().isSolo()) {
                cupid.changeTeam(Team.VILLAGER);
            }
            if (cupid.couple().isEmpty()) {
                couple.join(matchmaker);
                cupid.enterCouple(couple);
                updates.add(new GameUpdate.CoupleJoined(couple.number(), matchmaker, couple.lovers()));
            }
            return updates;
        }
    }

    private List<GameUpdate> die(Player victim, PlayerId killer, DeathCause cause) {
        return deaths.die(victim, killer, cause, time());
    }

    /** Once over, the game stays over: the winner never changes. */
    private void evaluateEnd() {
        if (!isOver()) {
            result = VictoryRules.evaluate(id(), players.values()).orElse(null);
        }
    }

    /**
     * @return every player, in configuration order
     */
    private List<PlayerId> playerIds() {
        return List.copyOf(players.keySet());
    }
}
