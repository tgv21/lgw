package com.lgw.backend.game;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.lgw.backend.live.VoicePresence;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * State of a game, as returned by the REST API.
 *
 * @param id                   game id
 * @param status               running, ended or interrupted
 * @param map                  name of the map set (full map: {@code GET /api/games/{id}/map})
 * @param phase                {@link Phase#DAY} or {@link Phase#NIGHT}; the game starts on day 1
 * @param day                  number of the current day (a night belongs to the day before it)
 * @param phaseDurationSeconds duration of a day and of a night
 * @param moveCooldownSeconds  minimum time between two moves of a player
 * @param phaseEndsAt          when the core switches to the next phase (approximate: the time the backend
 *                             received the last phase change, plus the duration); {@code null} once over
 * @param players              players in the order of the configuration
 * @param voteResults          outcome of the vote of each day that ended, oldest first
 * @param compositionVisible   whether the players see the roles still in play while the game runs (a setting of
 *                             the lobby, applied by the backend only)
 * @param rolesInPlay          number of living players of each role, sorted by role name; {@code null} while the
 *                             game runs if the composition is hidden
 * @param winningTeam          team that won, once {@link GameStatus#ENDED}
 * @param winners              players of the winning team (dead or alive), once {@link GameStatus#ENDED}
 * @param interruptionReason   why the game was stopped, once {@link GameStatus#INTERRUPTED}
 * @param createdBy            Discord id of the player who created the game ({@code null} in dev mode)
 * @param createdAt            creation time
 * @param log                  what the narrator announced, oldest first (see {@link LogEntry}); while the game runs,
 *                             a player only sees the public entries and the secret ones meant for them
 * @param secrets              what each player learnt with their abilities (player id → {@link PlayerSecrets}), only
 *                             players who learnt something; while the game runs, a player only sees their own
 * @param corpses              the corpses lying on the map, not reported yet: a player killed by the werewolves leaves
 *                             one where they died, for one day. While the game runs, a living player only sees those
 *                             of their own place
 * @param fullPlaces           the places where no one else can go (as many living players as their capacity); while
 *                             the game runs, a living player only learns it for the places next to theirs
 * @param departures           the players the viewer saw leave their place, and where they went, each until the end of
 *                             the wait after that move; only for a living player of a running game (whoever sees the
 *                             whole map does not need it)
 * @param revision             grows with every change of the game: of two states, the one with the higher revision is
 *                             the latest (an answer to a request may arrive after a newer live update)
 * @param secrecy              what the backend needs to hide while the game runs; never sent
 * @param inVoice ids of the players in the voice channels of the game (not in which one: it would tell who is with
 *                whom); {@code null} if unknown (no voice)
 * @param teamsVisible         whether the players see {@code teamsInPlay} even if the composition is hidden (a setting
 *                             of the lobby)
 * @param teamsInPlay          number of living players of each team, by the team of their role (a couple or an infection
 *                             does not show); {@code null} while the game runs if it is hidden
 * @param extraCapacity        seats every place gained since the start, on top of the capacities of the map
 * @param serverTime           when the backend sent this state: the clock of the browser may differ from the one of the
 *                             other dates by several seconds
 * @param phaseSkip            the anonymous votes to skip the current phase; {@code null} once the game is over
 * @param mayor                the mayor, known by everybody; {@code null} before the election, or if nobody was elected
 */
public record GameView(
        String id,
        GameStatus status,
        String map,
        Phase phase,
        int day,
        long phaseDurationSeconds,
        long moveCooldownSeconds,
        Instant phaseEndsAt,
        List<PlayerView> players,
        List<VoteResultView> voteResults,
        boolean compositionVisible,
        Map<String, Integer> rolesInPlay,
        String winningTeam,
        List<String> winners,
        String interruptionReason,
        String createdBy,
        Instant createdAt,
        List<LogEntry> log,
        Map<String, PlayerSecrets> secrets,
        List<Corpse> corpses,
        List<String> fullPlaces,
        List<Departure> departures,
        long revision,
        @JsonIgnore Secrecy secrecy,
        List<String> inVoice,
        boolean teamsVisible,
        Map<String, Integer> teamsInPlay,
        int extraCapacity,
        Instant serverTime,
        PhaseSkip phaseSkip,
        Mayor mayor) {

    /** Team whose members see each other while the game runs. */
    static final String WEREWOLF = "WEREWOLF";

    /** Death cause of a player who left the game for another lobby. */
    public static final String LEFT = "LEFT";

    public GameView {
        log = log == null ? List.of() : log;
        secrets = secrets == null ? Map.of() : secrets;
        corpses = corpses == null ? List.of() : corpses;
        fullPlaces = fullPlaces == null ? List.of() : fullPlaces;
        departures = departures == null ? List.of() : departures;
        secrecy = secrecy == null ? Secrecy.NONE : secrecy;
    }

    /** A game with the default move cooldown, without full places nor secret deaths, at revision 0. */
    public GameView(String id, GameStatus status, String map, Phase phase, int day, long phaseDurationSeconds,
                    Instant phaseEndsAt, List<PlayerView> players, List<VoteResultView> voteResults,
                    boolean compositionVisible, Map<String, Integer> rolesInPlay, String winningTeam,
                    List<String> winners, String interruptionReason, String createdBy, Instant createdAt,
                    List<LogEntry> log, Map<String, PlayerSecrets> secrets, List<Corpse> corpses) {
        this(id, status, map, phase, day, phaseDurationSeconds, MoveCooldown.DEFAULT_SECONDS, phaseEndsAt, players,
                voteResults, compositionVisible,
                rolesInPlay, winningTeam, winners, interruptionReason, createdBy, createdAt, log, secrets, corpses,
                List.of(), List.of(), 0, Secrecy.NONE, null, false, null, 0, null, null, null);
    }

    /**
     * The votes to skip the current phase: it ends at once when every living player voted. Nobody is told who voted, nor
     * how many players did (it would help to guess how many are alive).
     *
     * @param voted whether the viewer voted
     */
    public record PhaseSkip(boolean voted) {
    }

    /**
     * The mayor, elected on day 1, who decides when a vote is tied.
     *
     * @param playerId         the mayor; still them once dead (even if nobody knows it yet), until they have a successor
     * @param tied             the most voted players while the mayor chooses who is eliminated, otherwise empty
     * @param successionEndsAt until when the dead mayor may name their successor (one is then drawn at random), {@code null}
     *                         if they may not now; only told to them while the game runs
     */
    public record Mayor(String playerId, List<String> tied, Instant successionEndsAt) {

        public Mayor {
            tied = tied == null ? List.of() : List.copyOf(tied);
        }
    }

    /**
     * What the backend hides while the game runs, beyond the roles.
     *
     * @param hiddenDeaths the dead players whose death was not announced (player → who knows it: the victim, their
     *                     killer or the pack, and whoever found the corpse)
     * @param fullAround   for each place, the full places next to it
     * @param pack         the players who mark with the werewolves (their role marks, or they were infected), dead or
     *                     alive: they see each other as werewolves, whatever their real team (the white werewolf, a
     *                     werewolf or an infected player in a couple)
     * @param coupleSight  for each member of a couple, the lovers of their couple: they see their team ({@code COUPLE})
     * @param departures   the last moves, with who saw them
     * @param skipVoters   who voted to skip the current phase
     */
    public record Secrecy(Map<String, Set<String>> hiddenDeaths, Map<String, List<String>> fullAround, Set<String> pack,
                          Map<String, Set<String>> coupleSight, List<WitnessedDeparture> departures,
                          Set<String> skipVoters) {

        public static final Secrecy NONE = new Secrecy(Map.of(), Map.of());

        public Secrecy {
            hiddenDeaths = hiddenDeaths == null ? Map.of() : hiddenDeaths;
            fullAround = fullAround == null ? Map.of() : fullAround;
            pack = pack == null ? Set.of() : Set.copyOf(pack);
            coupleSight = coupleSight == null ? Map.of() : coupleSight;
            departures = departures == null ? List.of() : departures;
            skipVoters = skipVoters == null ? Set.of() : skipVoters;
        }

        /** Without pack nor couples: the werewolves are the players of the werewolf team. */
        public Secrecy(Map<String, Set<String>> hiddenDeaths, Map<String, List<String>> fullAround) {
            this(hiddenDeaths, fullAround, null, null, null, null);
        }
    }

    /**
     * Whether {@code player} marks with the werewolves: in the pack of the secrecy, or (without one, e.g. a view built
     * by hand) of the werewolf team.
     */
    private boolean inPack(PlayerView player) {
        if (player == null) {
            return false;
        }
        return secrecy.pack().isEmpty() ? WEREWOLF.equals(player.team()) : secrecy.pack().contains(player.id());
    }

    /** A game without corpses. */
    public GameView(String id, GameStatus status, String map, Phase phase, int day, long phaseDurationSeconds,
                    Instant phaseEndsAt, List<PlayerView> players, List<VoteResultView> voteResults,
                    boolean compositionVisible, Map<String, Integer> rolesInPlay, String winningTeam,
                    List<String> winners, String interruptionReason, String createdBy, Instant createdAt,
                    List<LogEntry> log, Map<String, PlayerSecrets> secrets) {
        this(id, status, map, phase, day, phaseDurationSeconds, phaseEndsAt, players, voteResults, compositionVisible,
                rolesInPlay, winningTeam, winners, interruptionReason, createdBy, createdAt, log, secrets, List.of());
    }

    /** A game where nobody learnt anything with an ability. */
    public GameView(String id, GameStatus status, String map, Phase phase, int day, long phaseDurationSeconds,
                    Instant phaseEndsAt, List<PlayerView> players, List<VoteResultView> voteResults,
                    boolean compositionVisible, Map<String, Integer> rolesInPlay, String winningTeam,
                    List<String> winners, String interruptionReason, String createdBy, Instant createdAt,
                    List<LogEntry> log) {
        this(id, status, map, phase, day, phaseDurationSeconds, phaseEndsAt, players, voteResults, compositionVisible,
                rolesInPlay, winningTeam, winners, interruptionReason, createdBy, createdAt, log, Map.of(), List.of());
    }

    /** A game without log entries. */
    public GameView(String id, GameStatus status, String map, Phase phase, int day, long phaseDurationSeconds,
                    Instant phaseEndsAt, List<PlayerView> players, List<VoteResultView> voteResults,
                    boolean compositionVisible, Map<String, Integer> rolesInPlay, String winningTeam,
                    List<String> winners, String interruptionReason, String createdBy, Instant createdAt) {
        this(id, status, map, phase, day, phaseDurationSeconds, phaseEndsAt, players, voteResults, compositionVisible,
                rolesInPlay, winningTeam, winners, interruptionReason, createdBy, createdAt, List.of());
    }

    /**
     * The game as a player sees it. While the game runs:
     * <ul>
     *   <li>roles and teams are secret: a player sees their own, and a werewolf (team) also sees the team (not the
     *       role) of the other werewolves; a seer sees the role and team of the players they saw; the others are
     *       {@code null}, except for the dead players (a death announces the role) and the revealed village
     *       idiot;</li>
     *   <li>what a player learnt with their abilities ({@link #secrets()}) is only shown to them;</li>
     *   <li>a living player only sees the players on the same place as them: the position of the others is
     *       {@code null}. A dead player sees every position; someone outside the game (spectator) sees none, and
     *       only learns what is public: they may be another account of a player;</li>
     *   <li>who killed whom is secret, except for the killer;</li>
     *   <li>a death is secret until it is announced (the vote, or the report of the corpse): the others still see the
     *       player alive, at an unknown place. The victim, their killer (the assassin) or the pack (werewolves), and
     *       whoever found the corpse know it; the role is only revealed by the announcement;</li>
     *   <li>a living player only sees the corpses of their place, the secret log entries meant for them, and which
     *       places next to theirs are full;</li>
     *   <li>a living player who saw someone leave their place learns where they went ({@link #departures()});</li>
     *   <li>against whom a player voted today is secret, except for the voter (everybody sees who voted);</li>
     *   <li>who voted to skip the phase is secret: a player only knows how many did, and whether they did;</li>
     *   <li>the speed, moves left and end of the wait after the last move are secret, except for the player;</li>
     *   <li>the roles still in play are hidden if the composition is not visible, and so is the size of the teams
     *       unless {@code teamsVisible}.</li>
     * </ul>
     * Once the game is over, everything is shown.
     *
     * @param viewerId id of the player looking at the game; {@code null} shows everything (dev tools, tests)
     */
    public GameView visibleTo(String viewerId) {
        if (viewerId == null || status != GameStatus.RUNNING) {
            return this;
        }
        PlayerView viewer = players.stream()
                .filter(player -> player.id().equals(viewerId))
                .findFirst()
                .orElse(null);
        PlayerSecrets viewerSecrets = secrets.get(viewerId);
        Set<String> seenByViewer = viewerSecrets == null ? Set.of() : viewerSecrets.seenPlayers();
        boolean viewerInPack = inPack(viewer);
        Set<String> viewerLovers = secrecy.coupleSight().getOrDefault(viewerId, Set.of());
        // A dead player whose corpse still lies on the map may yet be brought back to life: until it is gone, they
        // learn nothing more than a living player elsewhere (and nothing of any place).
        boolean awaitingBurial = viewer != null && !viewer.alive()
                && corpses.stream().anyMatch(corpse -> corpse.playerId().equals(viewerId));
        // The dead (once their corpse is gone) watch the whole map; a living player only sees their own place, and a
        // spectator no place at all.
        boolean seesEveryPlace = viewer != null && !viewer.alive() && !awaitingBurial;
        String viewerPlace = viewer == null || !viewer.alive() ? null : viewer.position();
        Map<String, Set<String>> hiddenDeaths = secrecy.hiddenDeaths();
        List<PlayerView> visible = players.stream()
                .map(player -> {
                    if (player.id().equals(viewerId)) {
                        return player.killedBy() == null || player.killedBy().equals(viewerId)
                                ? player : player.withKiller(null);
                    }
                    Set<String> knowers = hiddenDeaths.get(player.id());
                    boolean announcedDeath = !player.alive() && knowers == null;
                    boolean knowsDeath = knowers == null || seesEveryPlace || knowers.contains(viewerId);
                    boolean revealed = announcedDeath || player.roleRevealed() || seenByViewer.contains(player.id());
                    boolean packMate = viewerInPack && inPack(player);
                    // The pack knows who is in it, not the exact role of each werewolf (Warwick or a simple one), nor
                    // that one of them plays alone (the white werewolf) or is in love: they all look like werewolves.
                    // The members of a couple know its lovers.
                    PlayerView seen = revealed ? player
                            : packMate ? player.withRoleAndTeam(null, WEREWOLF)
                            : viewerLovers.contains(player.id()) ? player.withRoleAndTeam(null, player.team())
                            : player.withRoleAndTeam(null, null);
                    if (!seen.gainedAbilities().isEmpty()) {
                        // An infection is a secret of the infected player (and of the pack, who sees a werewolf).
                        seen = seen.withoutGainedAbilities();
                    }
                    if (seen.killedBy() != null && !seen.killedBy().equals(viewerId)) {
                        seen = seen.withKiller(null);
                    }
                    if (seen.votedFor() != null) {
                        seen = seen.withVote(null);
                    }
                    // A speed that grows at night would betray a werewolf.
                    seen = seen.withoutMovement();
                    if (!knowsDeath) {
                        // Nobody told them: still alive, somewhere else.
                        seen = seen.asAlive();
                    }
                    boolean shown = seesEveryPlace || (viewerPlace != null && viewerPlace.equals(seen.position()));
                    return shown ? seen : seen.withPosition(null);
                })
                .toList();
        List<LogEntry> heard = log.stream()
                .filter(entry -> entry.audience() == null || entry.audience().contains(viewerId)
                        || (seesEveryPlace && !entry.personal()))
                .map(entry -> entry.heardBy(viewerId))
                .toList();
        List<Corpse> found = corpses.stream()
                .filter(corpse -> seesEveryPlace || corpse.place().equals(viewerPlace)
                        || corpse.playerId().equals(viewerId))
                .toList();
        List<String> full = seesEveryPlace ? fullPlaces
                : viewerPlace == null ? List.of() : secrecy.fullAround().getOrDefault(viewerPlace, List.of());
        List<Departure> seenLeaving = viewer == null || !viewer.alive() ? List.of()
                : secrecy.departures().stream()
                        .filter(witnessed -> witnessed.witnesses().contains(viewerId))
                        .map(WitnessedDeparture::departure)
                        .toList();
        return new GameView(id, status, map, phase, day, phaseDurationSeconds, moveCooldownSeconds, phaseEndsAt, visible,
                voteResults,
                compositionVisible, compositionVisible ? rolesInPlay : null,
                winningTeam, winners, interruptionReason, createdBy, createdAt, heard,
                viewerSecrets == null ? Map.of() : Map.of(viewerId, viewerSecrets), found, full, seenLeaving, revision,
                Secrecy.NONE, inVoice, teamsVisible, compositionVisible || teamsVisible ? teamsInPlay : null,
                extraCapacity, serverTime,
                phaseSkip == null ? null : new PhaseSkip(secrecy.skipVoters().contains(viewerId)),
                mayor == null ? null
                        : new Mayor(mayor.playerId(), mayor.tied(),
                                mayor.playerId().equals(viewerId) ? mayor.successionEndsAt() : null));
    }

    /** The state as sent to a browser at {@code now}, with who is in voice. */
    GameView sent(VoicePresence voice, Instant now) {
        return new GameView(id, status, map, phase, day, phaseDurationSeconds, moveCooldownSeconds, phaseEndsAt, players,
                voteResults,
                compositionVisible, rolesInPlay, winningTeam, winners, interruptionReason, createdBy, createdAt, log,
                secrets, corpses, fullPlaces, departures, revision, secrecy,
                voice.among(players.stream().map(PlayerView::id).toList()), teamsVisible, teamsInPlay, extraCapacity,
                now, phaseSkip, mayor);
    }

    /**
     * A corpse lying on the map, not reported yet: only seen by the players of its place.
     *
     * @param playerId     the dead player
     * @param place        where they died
     * @param reportableAt from when it may be reported; the witch may bring the player back before that
     */
    public record Corpse(String playerId, String place, Instant reportableAt) {
    }

    /**
     * A player who left a place, as told to those who were there.
     *
     * @param playerId who left
     * @param from     the place they left
     * @param to       the place next to it where they went
     * @param until    when to stop showing it: the end of the wait of that player, who may be elsewhere afterwards
     */
    public record Departure(String playerId, String from, String to, Instant until) {
    }

    /** A departure and the living players who were on the place left; never sent as is. */
    record WitnessedDeparture(Departure departure, Set<String> witnesses) {

        WitnessedDeparture {
            witnesses = Set.copyOf(witnesses);
        }
    }

    /**
     * What a player learnt with their abilities, private to them while the game runs. Empty lists and {@code null}
     * when they learnt nothing of that kind.
     *
     * @param seenRoles   the roles they saw ({@code SEE}: seer, chatty seer), oldest first
     * @param protections the players they protected ({@code PROTECT}: bodyguard), oldest first; each one holds until
     *                    the end of the night of its day
     * @param loners      the last places where a single player stood ({@code SPOT_LONERS}: Warwick), during the
     *                    current night; {@code null} if not asked since nightfall
     * @param kills       the players they killed ({@code ASSASSINATE}: assassin), oldest first; {@code day} is the
     *                    number of the night
     * @param revivals    the players they brought back to life ({@code RESURRECT}: witch), oldest first
     * @param sensedMarks how many werewolves marked them at the end of each night ({@code SENSE_MARKS}: hunter), oldest
     *                    first
     * @param deathAbility the ability they may still use although dead ({@code SHOOT}: hunter), and until when;
     *                    {@code null} if none
     * @param shots       the players they shot once dead ({@code SHOOT}: hunter)
     * @param guesses     the roles they named ({@code GUESS}: Kira), oldest first; {@code day} is the night
     * @param preys       the players they chose to devour at dawn ({@code DEVOUR}: white werewolf), oldest first
     * @param infection   the night they armed their infection ({@code INFECT}: infect father), {@code null} if not yet
     * @param infected    the night the werewolves infected them, {@code null} if never
     * @param pairing     the lovers they paired ({@code PAIR}: cupid), {@code null} if not yet
     * @param couple      the couple they are in (or were in, once broken), {@code null} if none
     * @param teleports   the places they emptied ({@code TELEPORT}: trickster werewolf), oldest first; not whom
     *                    it moved, nor where
     * @param headcount   how many players stood on each place at the last count ({@code COUNT_PLAYERS}: little girl),
     *                    during the current night; {@code null} if not asked since nightfall
     */
    public record PlayerSecrets(List<RoleSight> seenRoles, List<Protection> protections, Loners loners,
                                List<AbilityUse> kills, List<AbilityUse> revivals, List<MarkSense> sensedMarks,
                                DeathAbility deathAbility, List<AbilityUse> shots, List<RoleSight> guesses,
                                List<AbilityUse> preys, Integer infection, Integer infected, Pairing pairing,
                                CoupleSecrets couple, List<PlaceUse> teleports, Headcount headcount) {

        public PlayerSecrets {
            seenRoles = seenRoles == null ? List.of() : List.copyOf(seenRoles);
            protections = protections == null ? List.of() : List.copyOf(protections);
            kills = kills == null ? List.of() : List.copyOf(kills);
            revivals = revivals == null ? List.of() : List.copyOf(revivals);
            sensedMarks = sensedMarks == null ? List.of() : List.copyOf(sensedMarks);
            shots = shots == null ? List.of() : List.copyOf(shots);
            guesses = guesses == null ? List.of() : List.copyOf(guesses);
            preys = preys == null ? List.of() : List.copyOf(preys);
            teleports = teleports == null ? List.of() : List.copyOf(teleports);
        }

        /** Without the abilities of the roles added with the couples. */
        public PlayerSecrets(List<RoleSight> seenRoles, List<Protection> protections, Loners loners,
                             List<AbilityUse> kills, List<AbilityUse> revivals) {
            this(seenRoles, protections, loners, kills, revivals, null, null, null, null, null, null, null, null, null, null,
                    null);
        }

        /** Without kills nor revivals. */
        public PlayerSecrets(List<RoleSight> seenRoles, List<Protection> protections, Loners loners) {
            this(seenRoles, protections, loners, List.of(), List.of());
        }

        /** The players whose role they saw. */
        Set<String> seenPlayers() {
            Set<String> players = new HashSet<>();
            seenRoles.forEach(sight -> players.add(sight.playerId()));
            return players;
        }
    }

    /**
     * A role seen by a seer.
     *
     * @param day      the day they saw it
     * @param playerId the seen player
     * @param role     their role
     */
    public record RoleSight(int day, String playerId, String role) {
    }

    /**
     * How many werewolves marked the hunter during a night.
     *
     * @param day   the number of the night
     * @param marks how many living werewolves marked them
     */
    public record MarkSense(int day, int marks) {
    }

    /**
     * An ability a dead player may still use ({@code SHOOT}).
     *
     * @param ability the ability
     * @param until   until when (approximate: the end of the phase after the death, as the backend counts it)
     */
    public record DeathAbility(String ability, Instant until) {
    }

    /**
     * The couple a cupid formed.
     *
     * @param day    the night of the pairing
     * @param lovers the two lovers
     */
    public record Pairing(int day, List<String> lovers) {

        public Pairing {
            lovers = lovers == null ? List.of() : List.copyOf(lovers);
        }
    }

    /**
     * The couple of a player, as they know it.
     *
     * @param number    number of the couple in the game, from 1
     * @param lovers    its two lovers (who die together)
     * @param partnerId the other lover, for a lover; {@code null} for a member who is not a lover (the cupid)
     * @param broken    whether a lover died (the couple no longer wins: its members are back in their own team)
     * @param messages  what the lovers wrote to each other, oldest first; only for the lovers
     */
    public record CoupleSecrets(int number, List<String> lovers, String partnerId, boolean broken,
                                List<CoupleChatMessage> messages) {

        public CoupleSecrets {
            lovers = lovers == null ? List.of() : List.copyOf(lovers);
            messages = messages == null ? List.of() : List.copyOf(messages);
        }
    }

    /**
     * A message of the chat of a couple.
     *
     * @param at       when the backend learnt it
     * @param playerId the lover who wrote it
     * @param text     what they wrote
     */
    public record CoupleChatMessage(Instant at, String playerId, String text) {
    }

    /**
     * A use of an ability on a player.
     *
     * @param day      the day (or the night, which has the number of its day) of the use
     * @param playerId the targeted player
     */
    public record AbilityUse(int day, String playerId) {
    }

    /**
     * A use of an ability on a place.
     *
     * @param day   the day (or the night, which has the number of its day) of the use
     * @param place the chosen place
     */
    public record PlaceUse(int day, String place) {
    }

    /**
     * A protection of a bodyguard: the player cannot be killed by the werewolves at the end of the night of that day.
     *
     * @param day      the day of the protection (the night that follows has the same number)
     * @param playerId the protected player
     */
    public record Protection(int day, String playerId) {
    }

    /**
     * The places where exactly one living player stood when Warwick asked ({@code SPOT_LONERS}).
     *
     * @param at     when the backend learnt it
     * @param day    the number of the night it was asked
     * @param places the places, in map order
     */
    public record Loners(Instant at, int day, List<String> places) {

        public Loners {
            places = places == null ? List.of() : List.copyOf(places);
        }

        /** The same answer, {@code place} added at the end or removed, as it holds a single player or not. */
        Loners with(String place, boolean lonely) {
            if (place == null || lonely == places.contains(place)) {
                return this;
            }
            List<String> updated = new java.util.ArrayList<>(places);
            if (lonely) {
                updated.add(place);
            } else {
                updated.remove(place);
            }
            return new Loners(at, day, updated);
        }
    }

    /**
     * How many living players stood on each place when the little girl counted them ({@code COUNT_PLAYERS}), not who.
     *
     * @param at     when the backend learnt it
     * @param day    the number of the night it was asked
     * @param counts number of living players on every place (0 included)
     */
    public record Headcount(Instant at, int day, Map<String, Integer> counts) {

        public Headcount {
            counts = counts == null ? Map.of() : Map.copyOf(counts);
        }

        /** The same answer, with {@code count} players on {@code place}. */
        Headcount with(String place, int count) {
            Map<String, Integer> updated = new java.util.HashMap<>(counts);
            updated.put(place, count);
            return new Headcount(at, day, updated);
        }
    }

    /**
     * Whether {@code viewerId} may see the marks of the werewolves ({@link GameMarks}) while the game runs: only
     * the players of the werewolf team, dead or alive. {@code null} (dev tools, tests) sees them.
     */
    public boolean showsMarksTo(String viewerId) {
        return viewerId == null || players.stream()
                .anyMatch(player -> player.id().equals(viewerId) && inPack(player));
    }

    /**
     * The vote of a day, revealed when the day ends.
     *
     * @param day          number of the day
     * @param votes        number of votes against each player who got at least one (player id → count)
     * @param eliminatedId the player eliminated by the village, {@code null} if nobody voted or on a tie
     */
    public record VoteResultView(int day, Map<String, Integer> votes, String eliminatedId) {
    }

    /**
     * An announcement of the narrator: public (every player of the game is told it, whatever their role), or
     * {@code secret} (only told to some players, e.g. an assassination to the assassin and the victim). The fields
     * that do not apply to its {@code type} are left out of the JSON.
     *
     * <ul>
     *   <li>{@link #GAME_STARTED}: the game starts ({@code phase}, {@code day});</li>
     *   <li>{@link #PHASE_CHANGED}: night falls or day breaks ({@code phase}, {@code day}: the new phase);</li>
     *   <li>{@link #PLAYER_DIED}: {@code playerId} died, {@code cause} {@code ADMIN}, {@code WEREWOLVES},
     *       {@code VOTE}, {@code ASSASSIN} or {@link #LEFT}, with their {@code role} and {@code team}, announced (never the
     *       killer). A death by the werewolves or the assassin is secret (told to the victim and the pack, or the
     *       assassin, without the role) until {@code reporterId} reports the corpse: then it is public;</li>
     *   <li>{@link #VOTE_STARTED}: the vote of the day is open (each day from day 2, right after daybreak);</li>
     *   <li>{@link #VOTE_RESULT}: the votes of {@code day} ({@code votes}: player id → count), {@code playerId} the
     *       eliminated player, {@code null} on a tie or without votes;</li>
     *   <li>{@link #MAYOR_ELECTED}: day 1 ends, {@code playerId} is the mayor ({@code null} if nobody voted), {@code votes}
     *       as above;</li>
     *   <li>{@link #TIE_BREAK}: the vote is tied between {@code players}, the mayor {@code playerId} chooses;</li>
     *   <li>{@link #MAYOR_NAMED}: {@code playerId} is the new mayor, named by the dead one (the only one of
     *       {@code players}), or drawn at random ({@code reason} {@link #RANDOM});</li>
     *   <li>{@link #ROLE_ANNOUNCED}: a chatty seer saw a player whose role is {@code role} (neither the player nor
     *       the seer is told);</li>
     *   <li>{@link #IDIOT_REVEALED}: the vote designated {@code playerId}, the village idiot ({@code role},
     *       {@code team}): they survive but lose their vote;</li>
     *   <li>{@link #PLAYER_REVIVED}: {@code playerId} is alive again, secret: told to them and to the witch only;</li>
     *   <li>{@link #TELEPORTED}: a trickster werewolf sent {@code playerId} to {@code place}, secret: told to them
     *       only (not by whom);</li>
     *   <li>{@link #PLACES_ENLARGED}: every place holds one more player, {@code count} more than at the start;</li>
     *   <li>{@link #GAME_ENDED}: {@code team} won ({@code SOLO}: a solo player won alone), {@code players} the
     *       winners;</li>
     *   <li>{@link #GAME_INTERRUPTED}: the game stopped, {@code reason}.</li>
     * </ul>
     *
     * @param at         when the backend learnt it
     * @param phase      phase of the game at that moment
     * @param day        day of the game at that moment
     * @param reporterId {@code PLAYER_DIED}: who reported the corpse, which announced the death
     * @param place      {@code BEAR_GROWLED}: the place of the bear tamer; like {@code playerId}, only told to the tamer
     *                   while the game runs
     * @param count      {@code BEAR_GROWLED}: the werewolves next to the tamer; {@code MARKS_SENSED}: the marks
     * @param ability    {@code DEATH_ABILITY}: the ability the dead player may still use
     * @param infected   {@code PLAYER_DIED} announced with the role: {@code true} if the dead player had been infected,
     *                   {@code null} otherwise
     * @param secret     {@code true} for a secret entry, {@code null} for a public one
     * @param audience   who is told a secret entry ({@code null}: everybody); never sent
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LogEntry(Instant at, String type, Phase phase, int day, String playerId, String cause,
                           String role, String team, Map<String, Integer> votes, List<String> players,
                           String reason, String reporterId, String place, Integer count, String ability,
                           Boolean infected, Boolean secret, @JsonIgnore Set<String> audience) {

        public LogEntry {
            audience = audience == null ? null : Set.copyOf(audience);
            secret = audience == null ? null : Boolean.TRUE;
            infected = Boolean.TRUE.equals(infected) ? Boolean.TRUE : null;
        }

        /** Without {@code infected}. */
        public LogEntry(Instant at, String type, Phase phase, int day, String playerId, String cause, String role,
                        String team, Map<String, Integer> votes, List<String> players, String reason,
                        String reporterId, String place, Integer count, String ability, Boolean secret,
                        Set<String> audience) {
            this(at, type, phase, day, playerId, cause, role, team, votes, players, reason, reporterId, place, count,
                    ability, null, secret, audience);
        }

        /** A public entry. */
        public LogEntry(Instant at, String type, Phase phase, int day, String playerId, String cause, String role,
                        String team, Map<String, Integer> votes, List<String> players, String reason) {
            this(at, type, phase, day, playerId, cause, role, team, votes, players, reason, null, null, null, null,
                    null, null);
        }

        /** An entry told to {@code audience} only ({@code null}: everybody). */
        private static LogEntry told(Instant at, String type, Phase phase, int day, String playerId, String team,
                                     List<String> players, String place, Integer count, String ability,
                                     Set<String> audience) {
            return new LogEntry(at, type, phase, day, playerId, null, null, team, null, players, null, null, place,
                    count, ability, null, audience);
        }

        public static final String GAME_STARTED = "GAME_STARTED";
        public static final String PHASE_CHANGED = "PHASE_CHANGED";
        public static final String PLAYER_DIED = "PLAYER_DIED";
        public static final String VOTE_STARTED = "VOTE_STARTED";
        public static final String VOTE_RESULT = "VOTE_RESULT";
        public static final String ROLE_ANNOUNCED = "ROLE_ANNOUNCED";
        public static final String IDIOT_REVEALED = "IDIOT_REVEALED";
        public static final String PLAYER_REVIVED = "PLAYER_REVIVED";
        public static final String GAME_ENDED = "GAME_ENDED";
        public static final String GAME_INTERRUPTED = "GAME_INTERRUPTED";
        public static final String BEAR_GROWLED = "BEAR_GROWLED";
        public static final String INFECTION_ANNOUNCED = "INFECTION_ANNOUNCED";
        public static final String PLAYER_INFECTED = "PLAYER_INFECTED";
        public static final String MARKS_SENSED = "MARKS_SENSED";
        public static final String DEATH_ABILITY = "DEATH_ABILITY";
        public static final String COUPLE_FORMED = "COUPLE_FORMED";
        public static final String COUPLE_JOINED = "COUPLE_JOINED";
        public static final String COUPLE_LEFT = "COUPLE_LEFT";
        public static final String TELEPORTED = "TELEPORTED";
        public static final String PLACES_ENLARGED = "PLACES_ENLARGED";
        public static final String MAYOR_ELECTED = "MAYOR_ELECTED";
        public static final String TIE_BREAK = "TIE_BREAK";
        public static final String MAYOR_NAMED = "MAYOR_NAMED";

        /** The {@code reason} of a {@link #MAYOR_NAMED} whose mayor was drawn at random. */
        public static final String RANDOM = "RANDOM";

        /** The secret entries that speak to one player about themselves: nobody else is told, not even the dead. */
        private static final Set<String> PERSONAL = Set.of(COUPLE_FORMED, COUPLE_JOINED, COUPLE_LEFT, MARKS_SENSED,
                DEATH_ABILITY, TELEPORTED);

        /** Whether only its audience is ever told while the game runs, even among those who watch the whole map. */
        boolean personal() {
            return PERSONAL.contains(type);
        }

        /** {@code playerId} was teleported to {@code place}: only told to them. */
        static LogEntry teleported(Instant at, Phase phase, int day, String playerId, String place) {
            return told(at, TELEPORTED, phase, day, playerId, null, null, place, null, null, Set.of(playerId));
        }

        /** Every place holds {@code extraCapacity} more players than at the start. Public. */
        static LogEntry placesEnlarged(Instant at, Phase phase, int day, int extraCapacity) {
            return told(at, PLACES_ENLARGED, phase, day, null, null, null, null, extraCapacity, null, null);
        }

        /**
         * The entry as {@code viewerId} hears it while the game runs: everybody hears the bear growl, but only its
         * tamer knows whose bear it is, and where.
         */
        LogEntry heardBy(String viewerId) {
            return !BEAR_GROWLED.equals(type) || viewerId.equals(playerId) ? this
                    : told(at, type, phase, day, null, null, null, null, count, null, null);
        }

        /**
         * The bear of {@code tamer} growls (or not) at daybreak: {@code werewolves} on their place. Public, without
         * the tamer nor the place ({@link #heardBy}).
         */
        static LogEntry bearGrowled(Instant at, Phase phase, int day, String tamer, String place, int werewolves) {
            return told(at, BEAR_GROWLED, phase, day, tamer, null, null, place, werewolves, null, null);
        }

        /** Somebody was infected instead of killed, nobody named. Public. */
        static LogEntry infectionAnnounced(Instant at, Phase phase, int day) {
            return told(at, INFECTION_ANNOUNCED, phase, day, null, null, null, null, null, null, null);
        }

        /** {@code playerId} was infected: told to them and to the pack. */
        static LogEntry infected(Instant at, Phase phase, int day, String playerId, Set<String> audience) {
            return told(at, PLAYER_INFECTED, phase, day, playerId, null, null, null, null, null, audience);
        }

        /** The hunter learns how many werewolves marked them tonight. */
        static LogEntry marksSensed(Instant at, Phase phase, int day, String hunter, int marks) {
            return told(at, MARKS_SENSED, phase, day, hunter, null, null, null, marks, null, Set.of(hunter));
        }

        /** The dead {@code playerId} may still use {@code ability} (the hunter's shot). */
        static LogEntry deathAbility(Instant at, Phase phase, int day, String playerId, String ability) {
            return told(at, DEATH_ABILITY, phase, day, playerId, null, null, null, null, ability, Set.of(playerId));
        }

        /** {@code lover} is told they are in love with {@code partner} ({@code players}: the lover, then the partner). */
        static LogEntry coupleFormed(Instant at, Phase phase, int day, String lover, String partner) {
            return told(at, COUPLE_FORMED, phase, day, lover, null, List.of(lover, partner), null, null, null,
                    Set.of(lover));
        }

        /** The cupid {@code member} joined the couple of {@code lovers}, which they formed. */
        static LogEntry coupleJoined(Instant at, Phase phase, int day, String member, List<String> lovers) {
            return told(at, COUPLE_JOINED, phase, day, member, null, lovers, null, null, null, Set.of(member));
        }

        /** The couple of {@code member} broke: they are back in {@code team}. */
        static LogEntry coupleLeft(Instant at, Phase phase, int day, String member, String team) {
            return told(at, COUPLE_LEFT, phase, day, member, team, null, null, null, null, Set.of(member));
        }

        static LogEntry of(Instant at, String type, Phase phase, int day) {
            return new LogEntry(at, type, phase, day, null, null, null, null, null, null, null);
        }

        static LogEntry death(Instant at, Phase phase, int day, String playerId, String cause, String role,
                              String team) {
            return death(at, phase, day, playerId, cause, role, team, false);
        }

        static LogEntry death(Instant at, Phase phase, int day, String playerId, String cause, String role,
                              String team, boolean infected) {
            return new LogEntry(at, PLAYER_DIED, phase, day, playerId, cause, role, team, null, null, null, null,
                    null, null, null, infected, null, null);
        }

        static LogEntry vote(Instant at, Phase phase, int day, Map<String, Integer> votes, String eliminatedId) {
            return new LogEntry(at, VOTE_RESULT, phase, day, eliminatedId, null, null, null, votes, null, null);
        }

        static LogEntry mayorElected(Instant at, Phase phase, int day, Map<String, Integer> votes, String mayor) {
            return new LogEntry(at, MAYOR_ELECTED, phase, day, mayor, null, null, null, votes, null, null);
        }

        static LogEntry tieBreak(Instant at, Phase phase, int day, String mayor, List<String> tied) {
            return new LogEntry(at, TIE_BREAK, phase, day, mayor, null, null, null, null, tied, null);
        }

        static LogEntry mayorNamed(Instant at, Phase phase, int day, String previous, String mayor,
                                   boolean random) {
            return new LogEntry(at, MAYOR_NAMED, phase, day, mayor, null, null, null, null, List.of(previous),
                    random ? RANDOM : null);
        }

        static LogEntry roleAnnounced(Instant at, Phase phase, int day, String role) {
            return new LogEntry(at, ROLE_ANNOUNCED, phase, day, null, null, role, null, null, null, null);
        }

        static LogEntry idiotRevealed(Instant at, Phase phase, int day, String playerId, String role, String team) {
            return new LogEntry(at, IDIOT_REVEALED, phase, day, playerId, null, role, team, null, null, null);
        }

        /** A death by the werewolves or the assassin, only told to {@code audience}, without the role. */
        static LogEntry secretDeath(Instant at, Phase phase, int day, String playerId, String cause,
                                    Set<String> audience) {
            return new LogEntry(at, PLAYER_DIED, phase, day, playerId, cause, null, null, null, null, null, null, null,
                    null, null, null, audience);
        }

        /** A death announced by the report of the corpse. */
        static LogEntry reported(Instant at, Phase phase, int day, String playerId, String cause, String role,
                                 String team, String reporterId) {
            return reported(at, phase, day, playerId, cause, role, team, reporterId, false);
        }

        static LogEntry reported(Instant at, Phase phase, int day, String playerId, String cause, String role,
                                 String team, String reporterId, boolean infected) {
            return new LogEntry(at, PLAYER_DIED, phase, day, playerId, cause, role, team, null, null, null, reporterId,
                    null, null, null, infected, null, null);
        }

        /** A player brought back to life, only told to {@code audience} (them and the witch). */
        static LogEntry revived(Instant at, Phase phase, int day, String playerId, Set<String> audience) {
            return new LogEntry(at, PLAYER_REVIVED, phase, day, playerId, null, null, null, null, null, null, null,
                    null, null, null, null, audience);
        }

        static LogEntry end(Instant at, Phase phase, int day, String winningTeam, List<String> winners) {
            return new LogEntry(at, GAME_ENDED, phase, day, null, null, null, winningTeam, null, winners, null);
        }

        static LogEntry interruption(Instant at, Phase phase, int day, String reason) {
            return new LogEntry(at, GAME_INTERRUPTED, phase, day, null, null, null, null, null, null, reason);
        }
    }

    /**
     * @param id        player id (Discord id)
     * @param name      name shown for the player (Discord display name, or the id)
     * @param avatarUrl Discord avatar of the player, or {@code null}
     * @param role      role given by the core ({@code villager}, {@code werewolf}); {@code null} when hidden
     * @param team      current team ({@code VILLAGER}, {@code WEREWOLF}); {@code null} when hidden from the viewer
     * @param alive     whether the player is still alive
     * @param position  place of the player on the map; {@code null} once dead (a dead player leaves the map),
     *                  or when hidden from the viewer (not on the same place)
     * @param killedBy  the player whose ability killed them; {@code null} if alive, killed by an administrator,
     *                  by the werewolves or by the vote, or hidden from the viewer
     * @param deathCause why the player died ({@code ADMIN}, {@code WEREWOLVES}, {@code VOTE}); {@code null} while
     *                  alive, or if the core did not say
     * @param voted     whether the player voted during the current day
     * @param votedFor  against whom the player voted during the current day; {@code null} if they did not vote, or
     *                  hidden from the viewer (only the voter sees it while the game runs)
     * @param speed      how many times the player may move during the current phase (the default speed of their
     *                   role, +1 at night for a role with {@code NIGHT_SPEED}); {@code null} if unknown or hidden from
     *                   the viewer (only the player sees it while the game runs: it would betray a werewolf at night)
     * @param movesLeft  how many moves the player has left this phase ({@code speed} minus the moves accepted since
     *                   the phase started); {@code null} like {@code speed}
     * @param nextMoveAt when the wait after the last move ends (approximate: the time the backend learnt the move,
     *                   plus {@code moveCooldownSeconds}; it may be past); {@code null} if the player never moved, or hidden from the viewer
     * @param roleRevealed  whether the role of the living player was announced to everybody (the village idiot spared
     *                      by the vote): everybody sees it
     * @param lostAbilities abilities of their role the player can no longer use (the revealed idiot loses
     *                      {@code VOTE}); public, like what made them lose it
     * @param gainedAbilities abilities the player gained during the game, beyond their role (an infected player gains
     *                      {@code MARK} and {@code NIGHT_SPEED}); only shown to the player while the game runs
     */
    public record PlayerView(String id, String name, String avatarUrl, String role, String team, boolean alive,
                             String position, String killedBy, String deathCause, boolean voted, String votedFor,
                             Integer speed, Integer movesLeft, Instant nextMoveAt, boolean roleRevealed,
                             List<String> lostAbilities, List<String> gainedAbilities) {

        public PlayerView {
            lostAbilities = lostAbilities == null ? List.of() : List.copyOf(lostAbilities);
            gainedAbilities = gainedAbilities == null ? List.of() : List.copyOf(gainedAbilities);
        }

        /** A player who gained no ability. */
        public PlayerView(String id, String name, String avatarUrl, String role, String team, boolean alive,
                          String position, String killedBy, String deathCause, boolean voted, String votedFor,
                          Integer speed, Integer movesLeft, Instant nextMoveAt, boolean roleRevealed,
                          List<String> lostAbilities) {
            this(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted, votedFor, speed,
                    movesLeft, nextMoveAt, roleRevealed, lostAbilities, List.of());
        }

        /** A player whose role was not revealed and who lost no ability. */
        public PlayerView(String id, String name, String avatarUrl, String role, String team, boolean alive,
                          String position, String killedBy, String deathCause, boolean voted, String votedFor,
                          Integer speed, Integer movesLeft, Instant nextMoveAt) {
            this(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted, votedFor, speed,
                    movesLeft, nextMoveAt, false, List.of());
        }

        /** A player without death cause nor vote. */
        public PlayerView(String id, String name, String avatarUrl, String role, String team, boolean alive,
                          String position, String killedBy) {
            this(id, name, avatarUrl, role, team, alive, position, killedBy, null, false, null);
        }

        /** A player whose speed is unknown and who never moved. */
        public PlayerView(String id, String name, String avatarUrl, String role, String team, boolean alive,
                          String position, String killedBy, String deathCause, boolean voted, String votedFor) {
            this(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted, votedFor, null, null,
                    null);
        }

        PlayerView withRoleAndTeam(String role, String team) {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor, speed, movesLeft, nextMoveAt, roleRevealed, lostAbilities, gainedAbilities);
        }

        PlayerView withPosition(String position) {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor, speed, movesLeft, nextMoveAt, roleRevealed, lostAbilities, gainedAbilities);
        }

        PlayerView withKiller(String killedBy) {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor, speed, movesLeft, nextMoveAt, roleRevealed, lostAbilities, gainedAbilities);
        }

        PlayerView withVote(String votedFor) {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor, speed, movesLeft, nextMoveAt, roleRevealed, lostAbilities, gainedAbilities);
        }

        /** Alive for a viewer who does not know they died: no death, no place. */
        PlayerView asAlive() {
            return new PlayerView(id, name, avatarUrl, role, team, true, null, null, null, voted, votedFor, speed,
                    movesLeft, nextMoveAt, false, lostAbilities, gainedAbilities);
        }

        PlayerView withoutMovement() {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor, null, null, null, roleRevealed, lostAbilities, gainedAbilities);
        }

        PlayerView withoutGainedAbilities() {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor, speed, movesLeft, nextMoveAt, roleRevealed, lostAbilities, List.of());
        }
    }
}
