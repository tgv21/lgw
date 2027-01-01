package com.lgw.backend.game;

import com.lgw.backend.map.GameMap;
import com.lgw.backend.role.GameRole;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The backend's copy of a game refereed by the core. Updated from the core's messages only:
 * the core is the referee, the backend just records the outcome. Thread-safe.
 */
final class Game {

    private final String id;
    private final String createdBy;
    private final Instant createdAt;
    private final String mapName;
    /** Role of each player, in the order of the configuration. Fixed for the whole game. */
    private final Map<String, String> roles;
    /** Team of each player: the base team of their role at the start. */
    private final Map<String, String> teams = new LinkedHashMap<>();
    /** How each player is shown (Discord name and avatar); the id as name when unknown. */
    private final Map<String, PlayerProfile> profiles = new LinkedHashMap<>();
    private final Map<String, Boolean> alive = new LinkedHashMap<>();
    /** Place of each living player on the map. */
    private final Map<String, String> positions = new LinkedHashMap<>();
    /** Who killed each player killed by an ability (admin kills have no killer). */
    private final Map<String, String> killers = new LinkedHashMap<>();
    /** Why each dead player died ({@code ADMIN}, {@code WEREWOLVES}, {@code VOTE}), when the core said it. */
    private final Map<String, String> deathCauses = new LinkedHashMap<>();
    /** The dead players who had been infected (PLAYER_KILLED.infected), said when their death is announced. */
    private final Set<String> infectedDeaths = new HashSet<>();
    /** Who voted during the current day, and against whom ({@code null} if the backend does not know). */
    private final Map<String, String> votes = new LinkedHashMap<>();
    /** The vote of each day that ended, oldest first. */
    private final List<GameView.VoteResultView> voteResults = new ArrayList<>();
    private final Duration phaseDuration;
    /** Minimum time between two moves of a player: the core enforces it, the backend only shows it. */
    private final Duration moveCooldown;
    /** Whether the players see the roles still in play while the game runs (a setting of the backend only). */
    private final boolean compositionVisible;
    /** Whether the players see how many of them each team still has, even if the composition is hidden. */
    private final boolean teamsVisible;
    /** Team of each player at the start (that of their role), unlike {@link #teams}. */
    private final Map<String, String> baseTeams;
    /** Seats every place gained since the start, on top of its capacity on the map. */
    private int extraCapacity;
    /** The announcements of the narrator, oldest first. */
    private final List<GameView.LogEntry> log = new ArrayList<>();
    /** Players killed because they left the game: their admin kill is sent, its answer not received yet. */
    private final Set<String> leaving = new HashSet<>();
    /** Who voted to skip the current phase. Anonymous: each player is only told about their own vote. */
    private final Set<String> skipVoters = new HashSet<>();
    /** Speed of each player given by the core at the start (moves allowed per phase), when it said it. */
    private final Map<String, Integer> speeds = new LinkedHashMap<>();
    /** Players who move one more time during the night ({@code NIGHT_SPEED}: from their role, or an infection). */
    private final Set<String> nightRunners;
    /** Players who mark with the werewolves ({@code MARK}: from their role, or an infection), dead or alive. */
    private final Set<String> pack;
    /** Abilities each player gained during the game (an infected player gains {@code MARK} and {@code NIGHT_SPEED}). */
    private final Map<String, List<String>> gainedAbilities = new HashMap<>();
    /** The night each infected player was infected. */
    private final Map<String, Integer> infections = new HashMap<>();
    /** The night each infect father armed his infection ({@code INFECT}). */
    private final Map<String, Integer> armedInfections = new HashMap<>();
    /** The couples of the game, by number. */
    private final Map<Integer, CoupleState> couples = new TreeMap<>();
    /** The couple of each of its members (lovers and others), while they are in it. */
    private final Map<String, Integer> coupleOf = new HashMap<>();
    /** The couple each cupid formed ({@code PAIR}). */
    private final Map<String, GameView.Pairing> pairings = new HashMap<>();
    /** How many werewolves marked each hunter, night after night ({@code SENSE_MARKS}). */
    private final Map<String, List<GameView.MarkSense>> sensedMarks = new HashMap<>();
    /** The ability each dead player may still use ({@code SHOOT}), with the phase of their death. */
    private final Map<String, PendingDeathAbility> deathAbilities = new HashMap<>();
    /** Players shot by each dead hunter ({@code SHOOT}). */
    private final Map<String, List<GameView.AbilityUse>> shots = new HashMap<>();
    /** Roles named by each Kira ({@code GUESS}), oldest first. */
    private final Map<String, List<GameView.RoleSight>> guesses = new HashMap<>();
    /** Preys chosen by each white werewolf ({@code DEVOUR}), oldest first. */
    private final Map<String, List<GameView.AbilityUse>> preys = new HashMap<>();
    /** Places emptied by each trickster werewolf ({@code TELEPORT}), oldest first. */
    private final Map<String, List<GameView.PlaceUse>> teleports = new HashMap<>();
    /** Moves accepted for each player during the current phase. */
    private final Map<String, Integer> movesThisPhase = new HashMap<>();
    /** When the backend learnt the last accepted move of each player. */
    private final Map<String, Instant> lastMoves = new HashMap<>();
    /** The last move of each player, with who saw them leave; dropped once too old to be shown. */
    private final Map<String, GameView.WitnessedDeparture> departures = new LinkedHashMap<>();
    /** Roles seen by each seer ({@code SEE}), oldest first. */
    private final Map<String, List<GameView.RoleSight>> seenRoles = new HashMap<>();
    /** Players protected by each bodyguard ({@code PROTECT}), oldest first. */
    private final Map<String, List<GameView.Protection>> protections = new HashMap<>();
    /** Last answer to {@code SPOT_LONERS} of each player, during the current night. */
    private final Map<String, GameView.Loners> loners = new HashMap<>();
    /** Last answer to {@code COUNT_PLAYERS} of each living player, during the current night. */
    private final Map<String, GameView.Headcount> headcounts = new HashMap<>();
    /** Living players whose role was announced to everybody (the village idiot spared by the vote). */
    private final Set<String> revealed = new HashSet<>();
    /** Abilities each player lost during the game (the revealed idiot loses {@code VOTE}). */
    private final Map<String, List<String>> lostAbilities = new HashMap<>();
    /**
     * How long a corpse cannot be reported after it appeared: the witch has that time to bring the player back. The same
     * in every game, with or without a witch, not to tell whether there is one.
     */
    static final Duration REPORT_DELAY = Duration.ofSeconds(10);
    /** Each corpse not reported yet (of a secret death), by dead player, in the order they appeared. */
    private final Map<String, GameView.Corpse> corpses = new LinkedHashMap<>();
    /**
     * The dead players whose death was not announced yet, and who knows it: the victim, the assassin or the pack, and
     * the players who saw the corpse.
     */
    private final Map<String, Set<String>> hiddenDeaths = new LinkedHashMap<>();
    /** The mayor as everybody knows them, still them once dead until they name their successor; {@code null} if none. */
    private String mayor;
    /** The most voted players, while the mayor chooses who is eliminated; empty most of the time. */
    private List<String> tied = List.of();
    /** Until when the dead mayor may name their successor; {@code null} most of the time. */
    private Instant successionEndsAt;
    /** Grows with every change (see {@link GameView#revision()}). */
    private long revision;
    /** Players killed by each assassin ({@code ASSASSINATE}), oldest first. */
    private final Map<String, List<GameView.AbilityUse>> kills = new HashMap<>();
    /** Players brought back to life by each witch ({@code RESURRECT}), oldest first. */
    private final Map<String, List<GameView.AbilityUse>> revivals = new HashMap<>();

    /**
     * A couple, as the backend follows it.
     *
     * @param lovers   the two lovers, in the order the core told them
     * @param members  its other members (the cupid who formed it), as far as the core told them
     */
    private record CoupleState(List<String> lovers, Set<String> members, List<GameView.CoupleChatMessage> messages,
                               boolean[] broken) {

        CoupleState() {
            this(new ArrayList<>(), new HashSet<>(), new ArrayList<>(), new boolean[1]);
        }

        String partnerOf(String lover) {
            return lovers.stream().filter(other -> !other.equals(lover)).findFirst().orElse(null);
        }
    }

    /**
     * An ability a dead player may still use, during the phase of their death and the next one.
     *
     * @param phaseIndex index of the phase of the death (see {@link #phaseIndex})
     */
    private record PendingDeathAbility(String ability, int phaseIndex) {
    }

    /** Number of the phase in the game: day 1 is 2, night 1 is 3, day 2 is 4... */
    private static int phaseIndex(Phase phase, int day) {
        return day * 2 + (phase == Phase.NIGHT ? 1 : 0);
    }

    private GameMap map;
    private GameStatus status = GameStatus.RUNNING;
    private Phase phase;
    private int day;
    private Instant phaseStartedAt;
    private String winningTeam;
    private List<String> winners;
    private String interruptionReason;
    /** When the game ended or was interrupted; {@code null} while it runs. */
    private Instant overSince;

    /**
     * @param map         copy of the map set, or {@code null} if the stored maps were not loaded yet
     * @param playerOrder players in the order of the configuration (may be {@code null}: order of the roles)
     * @param start       roles, teams, starting places and phase given by the core
     * @param profiles    how each player is shown (may be {@code null} or partial: the id is shown)
     * @param compositionVisible whether the players see the roles still in play while the game runs
     * @param teamsVisible whether they see how many players each team still has, even without the composition
     */
    Game(String id, String createdBy, Instant createdAt, GameMap map, List<String> playerOrder, Start start,
         Map<String, PlayerProfile> profiles, boolean compositionVisible, boolean teamsVisible) {
        this.id = id;
        this.compositionVisible = compositionVisible;
        this.teamsVisible = teamsVisible;
        this.baseTeams = new HashMap<>(start.teams());
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.mapName = start.map();
        this.map = map;
        this.phase = start.phase();
        this.day = start.day();
        this.phaseDuration = start.phaseDuration();
        this.moveCooldown = start.moveCooldown();
        this.phaseStartedAt = createdAt;
        this.roles = new LinkedHashMap<>();
        if (playerOrder != null) {
            for (String player : playerOrder) {
                if (start.roles().containsKey(player)) {
                    roles.put(player, start.roles().get(player));
                }
            }
        }
        start.roles().forEach(roles::putIfAbsent);
        start.teams().keySet().forEach(player -> roles.putIfAbsent(player, null));
        this.nightRunners = new HashSet<>(start.nightRunners());
        this.pack = new HashSet<>(start.markers());
        roles.keySet().forEach(player -> {
            teams.put(player, start.teams().get(player));
            if (start.speeds().get(player) != null) {
                speeds.put(player, start.speeds().get(player));
            }
            alive.put(player, true);
            this.profiles.put(player, profileOf(player, profiles));
            if (start.positions().containsKey(player)) {
                positions.put(player, start.positions().get(player));
            }
        });
        log.add(GameView.LogEntry.of(createdAt, GameView.LogEntry.GAME_STARTED, phase, day));
    }

    /** A game whose teams are not counted for the players when the composition is hidden. */
    Game(String id, String createdBy, Instant createdAt, GameMap map, List<String> playerOrder, Start start,
         Map<String, PlayerProfile> profiles, boolean compositionVisible) {
        this(id, createdBy, createdAt, map, playerOrder, start, profiles, compositionVisible, false);
    }

    /**
     * How the core started a game ({@code GAME_CREATED}).
     *
     * @param roles        role of each player
     * @param teams        team of each player
     * @param speeds       speed of each player (moves allowed per phase); may be empty (older core)
     * @param positions    starting place of each player
     * @param moveCooldown minimum time between two moves of a player, whatever their speed and across phase changes;
     *                     {@code null}: the default one
     * @param nightRunners players whose role has {@code NIGHT_SPEED}: +1 speed during the night (the core does not
     *                     announce speed changes, the backend applies the rule of the role)
     * @param markers      players whose role has {@code MARK}: the pack, who see each other (without it: the players
     *                     of the werewolf team)
     */
    record Start(String map, Map<String, String> roles, Map<String, String> teams, Map<String, Integer> speeds,
                 Map<String, String> positions, Phase phase, int day, Duration phaseDuration,
                 Duration moveCooldown, Set<String> nightRunners, Set<String> markers) {

        Start {
            roles = roles == null ? Map.of() : roles;
            teams = teams == null ? Map.of() : teams;
            speeds = speeds == null ? Map.of() : speeds;
            positions = positions == null ? Map.of() : positions;
            phase = phase == null ? Phase.DAY : phase;
            moveCooldown = moveCooldown == null ? Duration.ofSeconds(MoveCooldown.DEFAULT_SECONDS) : moveCooldown;
            nightRunners = nightRunners == null ? Set.of() : nightRunners;
            if (markers == null || markers.isEmpty()) {
                Set<String> werewolves = new HashSet<>();
                teams.forEach((player, team) -> {
                    if (GameView.WEREWOLF.equals(team)) {
                        werewolves.add(player);
                    }
                });
                markers = werewolves;
            }
        }

        /** The pack: the players of the werewolf team. Default move cooldown. */
        Start(String map, Map<String, String> roles, Map<String, String> teams, Map<String, Integer> speeds,
              Map<String, String> positions, Phase phase, int day, Duration phaseDuration, Set<String> nightRunners) {
            this(map, roles, teams, speeds, positions, phase, day, phaseDuration, null, nightRunners, null);
        }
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

    Instant createdAt() {
        return createdAt;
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

    /** Whether the game has been over (ended or interrupted) since {@code limit} or earlier. */
    synchronized boolean isOverSince(Instant limit) {
        return overSince != null && !overSince.isAfter(limit);
    }

    synchronized GameStatus status() {
        return status;
    }

    synchronized Phase phase() {
        return phase;
    }

    /** Role of each living player (in the order of the players), {@code null} when unknown. */
    synchronized Map<String, String> livingRoles() {
        Map<String, String> living = new LinkedHashMap<>();
        roles.forEach((player, role) -> {
            if (Boolean.TRUE.equals(alive.get(player))) {
                living.put(player, role);
            }
        });
        return living;
    }

    synchronized boolean hasPlayer(String player) {
        return roles.containsKey(player);
    }

    synchronized boolean isAlive(String player) {
        return Boolean.TRUE.equals(alive.get(player));
    }

    /**
     * The player leaves the game (they joined another lobby): the admin kill about to be sent to the core is their
     * departure ({@link GameView#LEFT}).
     *
     * @return whether they were a living player of the running game
     */
    synchronized boolean leave(String player) {
        if (status != GameStatus.RUNNING || !Boolean.TRUE.equals(alive.get(player))) {
            return false;
        }
        leaving.add(player);
        return true;
    }

    /** The departure of the player did not go through (the core refused or did not answer the kill). */
    synchronized void cancelLeave(String player) {
        leaving.remove(player);
    }

    /**
     * The player dies and leaves the map. An admin kill of a player who is leaving ({@link #leave}) is their
     * departure: cause {@link GameView#LEFT}.
     *
     * @param killer the player whose ability killed them, {@code null} for an administration kill or a vote
     * @param cause  why the player died ({@code ADMIN}, {@code WEREWOLVES}, {@code VOTE}), {@code null} if unknown
     * @param at     when the backend learnt it
     */
    synchronized void kill(String player, String killer, String cause, Instant at) {
        kill(player, killer, cause, false, at);
    }

    /**
     * As {@link #kill(String, String, String, Instant)}, for a player who had been infected or not ({@code infected}:
     * said with the announcement of the death).
     */
    synchronized void kill(String player, String killer, String cause, boolean infected, Instant at) {
        if (infected) {
            infectedDeaths.add(player);
        } else {
            infectedDeaths.remove(player);
        }
        boolean wasAlive = Boolean.TRUE.equals(alive.get(player));
        if ((cause == null || "ADMIN".equals(cause)) && killer == null && leaving.remove(player)) {
            cause = GameView.LEFT;
        }
        alive.replace(player, false);
        String place = positions.remove(player);
        headcounts.remove(player); // the dead no longer count anybody
        recount(place);
        if (killer != null) {
            killers.put(player, killer);
            if ("ASSASSIN".equals(cause) && wasAlive) {
                kills.computeIfAbsent(killer, key -> new ArrayList<>()).add(new GameView.AbilityUse(day, player));
            }
            if (HUNTER.equals(cause) && wasAlive) {
                shots.computeIfAbsent(killer, key -> new ArrayList<>()).add(new GameView.AbilityUse(day, player));
                // One shot per game.
                deathAbilities.remove(killer);
            }
        }
        if (cause != null) {
            deathCauses.put(player, cause);
        }
        // The core drops the vote of a player who dies during the day.
        votes.remove(player);
        if (!wasAlive) {
            return;
        }
        // The couple of a lover breaks with their death (the core kills the other lover and frees the other members).
        Integer number = coupleOf.get(player);
        CoupleState couple = number == null ? null : couples.get(number);
        if (couple != null && couple.lovers().contains(player)) {
            couple.broken()[0] = true;
        }
        if (HUNTER_ROLE.equals(roles.get(player)) && !shots.containsKey(player)) {
            // The core confirms it right after (DEATH_ABILITY_AVAILABLE): the hunter must not join the voice of the dead
            // in between.
            deathAbilities.put(player, new PendingDeathAbility(GameService.SHOOT, phaseIndex(phase, day)));
        }
        Set<String> knowers = secretKnowers(player, killer, cause, couple);
        if (knowers != null) {
            // A murder in the dark: only the victim and the murderers know it, until the corpse is reported.
            hiddenDeaths.put(player, knowers);
            log.add(GameView.LogEntry.secretDeath(at, phase, day, player, cause, knowers));
            if (!ASSASSIN.equals(cause) && place != null) {
                // The corpse is there from now on (CORPSE_APPEARED follows): the dead player must not watch the whole
                // map in between.
                addCorpse(player, place, at);
            }
        } else {
            // The other deaths are announced at once, with the role of the dead player.
            hiddenDeaths.remove(player);
            log.add(GameView.LogEntry.death(at, phase, day, player, cause, roles.get(player), teams.get(player),
                    infected));
        }
    }

    private static final String WEREWOLVES = "WEREWOLVES";
    private static final String ASSASSIN = "ASSASSIN";
    private static final String HUNTER = "HUNTER";
    /** The role of the players who shoot once dead. */
    private static final String HUNTER_ROLE = "hunter";
    /** The role that forms a couple: without one, the couple was drawn at random. */
    private static final String CUPID_ROLE = "cupid";
    private static final String KIRA = "KIRA";
    private static final String WHITE_WEREWOLF = "WHITE_WEREWOLF";
    private static final String LOVE = "LOVE";

    /**
     * Who knows a death that is not announced, {@code null} for a death announced at once (with the role): a kill in the
     * dark (the werewolves, the assassin, Kira, the white werewolf) is only known by the victim and the killers; the
     * lover who dies of grief keeps the secret of the other lover's death (whoever knew it learns both).
     */
    private Set<String> secretKnowers(String player, String killer, String cause, CoupleState couple) {
        Set<String> knowers = new HashSet<>();
        knowers.add(player);
        switch (cause == null ? "" : cause) {
            case WEREWOLVES -> knowers.addAll(pack);
            case ASSASSIN, KIRA, WHITE_WEREWOLF -> {
                if (killer != null) {
                    knowers.add(killer);
                }
            }
            case LOVE -> {
                String partner = couple == null ? null : couple.partnerOf(player);
                Set<String> partnerKnowers = partner == null ? null : hiddenDeaths.get(partner);
                if (partnerKnowers == null) {
                    return null;
                }
                knowers.addAll(partnerKnowers);
            }
            default -> {
                return null;
            }
        }
        return knowers;
    }

    /**
     * {@code reporter} reports the corpse of {@code dead}, which lies on their place: the death is announced to
     * everybody, with the role, and the corpse is taken away (it can no longer be brought back to life).
     *
     * @throws GameExceptions.EventRejectedException if the game is over, the reporter is dead, there is no corpse of
     *                                               {@code dead} on their place, or it appeared less than
     *                                               {@link #REPORT_DELAY} ago
     */
    synchronized void report(String reporter, String dead, Instant at) {
        if (status != GameStatus.RUNNING) {
            throw new GameExceptions.EventRejectedException("game is over");
        }
        if (!Boolean.TRUE.equals(alive.get(reporter))) {
            throw new GameExceptions.EventRejectedException("dead players cannot report a corpse");
        }
        GameView.Corpse corpse = corpses.get(dead);
        if (corpse == null || !corpse.place().equals(positions.get(reporter))) {
            throw new GameExceptions.EventRejectedException("no corpse of this player on your place");
        }
        if (at.isBefore(corpse.reportableAt())) {
            throw new GameExceptions.EventRejectedException("this corpse cannot be reported yet");
        }
        corpses.remove(dead);
        hiddenDeaths.remove(dead);
        log.add(GameView.LogEntry.reported(at, phase, day, dead, deathCauses.get(dead), roles.get(dead),
                teams.get(dead), reporter, infectedDeaths.contains(dead)));
    }

    /** Whether a corpse of {@code player}, not reported yet, lies on the map. */
    synchronized boolean hasCorpse(String player) {
        return corpses.containsKey(player);
    }

    /** One more change: see {@link GameView#revision()}. */
    synchronized void touch() {
        revision++;
    }

    /**
     * The player voted during the current day; a new vote replaces the previous one.
     *
     * @param target against whom, {@code null} if unknown (the core does not say it)
     */
    synchronized void vote(String voter, String target) {
        votes.put(voter, target);
    }

    /** The player voted to skip the current phase, or withdrew their vote ({@code PHASE_SKIP_VOTED}). */
    synchronized void voteToSkip(String voter, boolean skip) {
        if (skip) {
            skipVoters.add(voter);
        } else {
            skipVoters.remove(voter);
        }
    }

    /** The day is over: its votes are revealed, and the next day starts without votes. */
    synchronized void endVote(int day, Map<String, Integer> counts, String eliminated, Instant at) {
        Map<String, Integer> copy = Collections.unmodifiableMap(new LinkedHashMap<>(counts == null ? Map.of() : counts));
        voteResults.add(new GameView.VoteResultView(day, copy, eliminated));
        votes.clear();
        tied = List.of();
        log.add(GameView.LogEntry.vote(at, phase, day, copy, eliminated));
    }

    /** The election of day 1 is over; {@code elected} is {@code null} if nobody voted ({@code MAYOR_ELECTED}). */
    synchronized void electMayor(Map<String, Integer> counts, String elected, Instant at) {
        mayor = elected;
        votes.clear();
        log.add(GameView.LogEntry.mayorElected(at, phase, day, counts, elected));
    }

    /**
     * The vote is tied: the mayor has {@code duration} to choose who is eliminated among {@code players}
     * ({@code TIE_BREAK_STARTED}).
     */
    synchronized void startTieBreak(List<String> players, Duration duration, Instant at) {
        tied = List.copyOf(players);
        skipVoters.clear();
        // The day now ends after that time: as if it had started one phase before.
        phaseStartedAt = at.plus(duration).minus(phaseDuration);
        log.add(GameView.LogEntry.tieBreak(at, phase, day, mayor, tied));
    }

    /** The dead mayor may name their successor until {@code endsAt} ({@code SUCCESSION_OPENED}). */
    synchronized void openSuccession(Instant endsAt) {
        successionEndsAt = endsAt;
    }

    /** The dead mayor {@code previous} named {@code successor}, or they were drawn at {@code random} ({@code MAYOR_NAMED}). */
    synchronized void nameMayor(String previous, String successor, boolean random, Instant at) {
        mayor = successor;
        successionEndsAt = null;
        log.add(GameView.LogEntry.mayorNamed(at, phase, day, previous, successor, random));
    }

    /**
     * A dead player left a corpse on {@code place} ({@code CORPSE_APPEARED}). Kept only for a secret death (an
     * announced one has nothing to report); the players of the place find it at once. A corpse already known keeps the
     * time it appeared.
     */
    synchronized void addCorpse(String player, String place, Instant at) {
        Set<String> knowers = hiddenDeaths.get(player);
        if (Boolean.TRUE.equals(alive.get(player)) || knowers == null || place == null) {
            return;
        }
        GameView.Corpse known = corpses.get(player);
        corpses.put(player, new GameView.Corpse(player, place,
                known == null ? at.plus(REPORT_DELAY) : known.reportableAt()));
        positions.forEach((other, position) -> {
            if (place.equals(position)) {
                knowers.add(other);
            }
        });
    }

    /** The corpse of {@code player} disappeared ({@code CORPSE_REMOVED}). */
    synchronized void removeCorpse(String player) {
        corpses.remove(player);
    }

    /**
     * A witch brought a dead player back to life on {@code place} ({@code PLAYER_REVIVED}): their corpse is gone. Not
     * announced: their death was secret, only them and the witch are told.
     */
    synchronized void revive(String witch, String player, String place, Instant at) {
        if (!roles.containsKey(player) || Boolean.TRUE.equals(alive.get(player))) {
            return;
        }
        alive.put(player, true);
        positions.put(player, place);
        deathCauses.remove(player);
        killers.remove(player);
        corpses.remove(player);
        hiddenDeaths.remove(player);
        // A hunter who did not shoot may shoot after their next death (the core tells it again).
        deathAbilities.remove(player);
        infectedDeaths.remove(player);
        recount(place);
        Set<String> told = new HashSet<>();
        told.add(player);
        if (witch != null) {
            told.add(witch);
            revivals.computeIfAbsent(witch, key -> new ArrayList<>()).add(new GameView.AbilityUse(day, player));
        }
        log.add(GameView.LogEntry.revived(at, phase, day, player, told));
    }

    // --- Roles of the couples (hunter, bear tamer, cupid, Kira, infect father, white werewolf) ---

    /** The dead {@code player} may still use {@code ability} during this phase and the next ({@code SHOOT}). */
    synchronized void deathAbilityAvailable(String player, String ability, Instant at) {
        if (!roles.containsKey(player)) {
            return;
        }
        deathAbilities.put(player, new PendingDeathAbility(ability, phaseIndex(phase, day)));
        log.add(GameView.LogEntry.deathAbility(at, phase, day, player, ability));
    }

    /** Whether the dead {@code player} may still use {@code ability}: told by the core, and not too late. */
    synchronized boolean canUseWhenDead(String player, String ability) {
        PendingDeathAbility pending = deathAbilities.get(player);
        return pending != null && pending.ability().equals(ability) && !Boolean.TRUE.equals(alive.get(player))
                && phaseIndex(phase, day) - pending.phaseIndex() <= 1;
    }

    /** The hunter learns how many werewolves marked them during the night that ends ({@code MARKS_COUNTED}). */
    synchronized void senseMarks(String hunter, int marks, Instant at) {
        sensedMarks.computeIfAbsent(hunter, key -> new ArrayList<>()).add(new GameView.MarkSense(day, marks));
        log.add(GameView.LogEntry.marksSensed(at, phase, day, hunter, marks));
    }

    /** The bear of {@code tamer} counted {@code werewolves} on their place at daybreak ({@code BEAR_GROWLED}). */
    synchronized void bearGrowled(String tamer, String place, int werewolves, Instant at) {
        log.add(GameView.LogEntry.bearGrowled(at, phase, day, tamer, place, werewolves));
    }

    /** {@code lover} is in love with {@code partner}, in couple {@code number} ({@code COUPLE_FORMED}). */
    synchronized void coupleFormed(int number, String lover, String partner, Instant at) {
        CoupleState couple = couples.computeIfAbsent(number, key -> new CoupleState());
        for (String member : List.of(lover, partner)) {
            if (!couple.lovers().contains(member)) {
                couple.lovers().add(member);
            }
            coupleOf.put(member, number);
            teams.put(member, COUPLE);
        }
        log.add(GameView.LogEntry.coupleFormed(at, phase, day, lover, partner));
    }

    /** Whether both lovers of couple {@code number} were told ({@code COUPLE_FORMED} twice). */
    synchronized boolean coupleComplete(int number) {
        CoupleState couple = couples.get(number);
        return couple != null && couple.lovers().size() == 2 && log.stream().filter(entry ->
                GameView.LogEntry.COUPLE_FORMED.equals(entry.type()) && couple.lovers().contains(entry.playerId())).count() >= 2;
    }

    /** The lovers of couple {@code number}, as far as known. */
    synchronized List<String> loversOf(int number) {
        CoupleState couple = couples.get(number);
        return couple == null ? List.of() : List.copyOf(couple.lovers());
    }

    /** The cupid {@code cupid} paired {@code lovers} during the current night ({@code PAIR}). */
    synchronized void pair(String cupid, List<String> lovers) {
        pairings.putIfAbsent(cupid, new GameView.Pairing(day, lovers));
    }

    /** {@code member} (the cupid) joined couple {@code number}, of {@code lovers} ({@code COUPLE_JOINED}). */
    synchronized void coupleJoined(int number, String member, List<String> lovers, Instant at) {
        CoupleState couple = couples.computeIfAbsent(number, key -> new CoupleState());
        lovers.forEach(lover -> {
            if (!couple.lovers().contains(lover)) {
                couple.lovers().add(lover);
            }
        });
        couple.members().add(member);
        coupleOf.put(member, number);
        teams.put(member, COUPLE);
        pairings.putIfAbsent(member, new GameView.Pairing(day, lovers));
        log.add(GameView.LogEntry.coupleJoined(at, phase, day, member, lovers));
    }

    /** The couple of {@code member} broke: they are back in {@code team} ({@code COUPLE_LEFT}). */
    synchronized void coupleLeft(int number, String member, String team, Instant at) {
        CoupleState couple = couples.get(number);
        if (couple != null) {
            couple.broken()[0] = true;
        }
        coupleOf.remove(member);
        if (team != null) {
            teams.put(member, team);
        }
        log.add(GameView.LogEntry.coupleLeft(at, phase, day, member, team));
    }

    /** {@code writer} wrote {@code text} to the other lover ({@code COUPLE_MESSAGE}). */
    synchronized void coupleMessage(int number, String writer, String text, Instant at) {
        CoupleState couple = couples.computeIfAbsent(number, key -> new CoupleState());
        couple.messages().add(new GameView.CoupleChatMessage(at, writer, text));
    }

    /** Whether {@code player} is a living lover of a couple that is not broken (who may write to the other one). */
    synchronized boolean isLivingLover(String player) {
        Integer number = coupleOf.get(player);
        CoupleState couple = number == null ? null : couples.get(number);
        return couple != null && !couple.broken()[0] && couple.lovers().contains(player)
                && Boolean.TRUE.equals(alive.get(player));
    }

    /** Kira named {@code role} for {@code target} during the current night ({@code ROLE_GUESSED}). */
    synchronized void guess(String kira, String target, String role) {
        guesses.computeIfAbsent(kira, key -> new ArrayList<>()).add(new GameView.RoleSight(day, target, role));
    }

    /** The white werewolf chose {@code target}, who dies at dawn ({@code PREY_CHOSEN}). */
    synchronized void prey(String whiteWerewolf, String target) {
        preys.computeIfAbsent(whiteWerewolf, key -> new ArrayList<>()).add(new GameView.AbilityUse(day, target));
    }

    /** The infect father armed his infection for the current night ({@code INFECTION_ARMED}). */
    synchronized void armInfection(String infectFather) {
        armedInfections.putIfAbsent(infectFather, day);
    }

    /**
     * {@code player} was infected instead of killed ({@code PLAYER_INFECTED}): they mark with the pack and move faster
     * at night; they join the werewolves (a member of a couple stays in the couple team, the werewolves are the team
     * they get back when it breaks: COUPLE_LEFT). Told to them and to the pack, who sees a new werewolf.
     */
    synchronized void infect(String player, Instant at) {
        if (!roles.containsKey(player) || infections.containsKey(player)) {
            return;
        }
        infections.put(player, day);
        List<String> gained = gainedAbilities.computeIfAbsent(player, key -> new ArrayList<>());
        for (String ability : List.of(GameService.MARK, GameRole.NIGHT_SPEED)) {
            if (!gained.contains(ability)) {
                gained.add(ability);
            }
        }
        nightRunners.add(player);
        if (!coupleOf.containsKey(player)) {
            teams.put(player, GameView.WEREWOLF);
        }
        pack.add(player);
        log.add(GameView.LogEntry.infected(at, phase, day, player, Set.copyOf(pack)));
    }

    /** Somebody was infected, nobody named ({@code INFECTION_ANNOUNCED}). */
    synchronized void announceInfection(Instant at) {
        log.add(GameView.LogEntry.infectionAnnounced(at, phase, day));
    }

    /** Team of the members of a couple. */
    private static final String COUPLE = "COUPLE";

    /** A seer saw the role of a player ({@code ROLE_SEEN}), during the current day. */
    synchronized void see(String seer, String target, String role) {
        seenRoles.computeIfAbsent(seer, key -> new ArrayList<>()).add(new GameView.RoleSight(day, target, role));
    }

    /** A chatty seer saw a role, announced to everybody without saying whose ({@code ROLE_ANNOUNCED}). */
    synchronized void announceRole(String role, Instant at) {
        log.add(GameView.LogEntry.roleAnnounced(at, phase, day, role));
    }

    /** A bodyguard protects a player for the night of the current day ({@code PLAYER_PROTECTED}). */
    synchronized void protect(String bodyguard, String target) {
        protections.computeIfAbsent(bodyguard, key -> new ArrayList<>()).add(new GameView.Protection(day, target));
    }

    /** The places where a single player stands, as {@code player} asked during the night ({@code LONERS_SPOTTED}). */
    synchronized void spotLoners(String player, List<String> places, Instant at) {
        if (phase != Phase.NIGHT) {
            return; // only worth the night it was asked: never kept once the day came
        }
        loners.put(player, new GameView.Loners(at, day, places));
    }

    /** How many players stand on each place, as {@code player} asked during the night ({@code PLAYERS_COUNTED}). */
    synchronized void countPlayers(String player, Map<String, Integer> counts, Instant at) {
        if (phase != Phase.NIGHT || !Boolean.TRUE.equals(alive.get(player))) {
            return; // only worth the night it was asked, to a living player
        }
        headcounts.put(player, new GameView.Headcount(at, day, counts));
    }

    /**
     * The vote designated the village idiot, who survives ({@code IDIOT_REVEALED}): their role is announced to
     * everybody and they lose {@code VOTE}.
     */
    synchronized void revealIdiot(String player, Instant at) {
        if (!revealed.add(player)) {
            return;
        }
        lostAbilities.computeIfAbsent(player, key -> new ArrayList<>()).add(GameService.VOTE);
        votes.remove(player);
        log.add(GameView.LogEntry.idiotRevealed(at, phase, day, player, roles.get(player), teams.get(player)));
    }

    /** The core accepted a move of the player, learnt at {@code at}: it counts against their speed this phase. */
    synchronized void move(String player, String to, Instant at) {
        if (Boolean.TRUE.equals(alive.get(player))) {
            String from = positions.put(player, to);
            witnessDeparture(player, from, to, at);
            // What Warwick and the little girl know is stale until the core answers again: the two places are counted again now.
            recount(from, to);
            findCorpses(player, to);
            movesThisPhase.merge(player, 1, Integer::sum);
            lastMoves.put(player, at);
        }
    }

    /** Whoever reaches a corpse finds it. */
    private void findCorpses(String player, String to) {
        corpses.forEach((dead, corpse) -> {
            if (corpse.place().equals(to) && hiddenDeaths.containsKey(dead)) {
                hiddenDeaths.get(dead).add(player);
            }
        });
    }

    /**
     * A trickster werewolf sent {@code player} to a random place ({@code PLAYER_TELEPORTED}). It is not one of their
     * moves, and they vanish: nobody sees where they went.
     */
    synchronized void teleport(String player, String to, Instant at) {
        if (!Boolean.TRUE.equals(alive.get(player))) {
            return;
        }
        String from = positions.put(player, to);
        // Where they were last seen going is no longer where they are.
        departures.remove(player);
        recount(from, to);
        findCorpses(player, to);
        log.add(GameView.LogEntry.teleported(at, phase, day, player, to));
    }

    /** The trickster werewolf emptied {@code place} ({@code PLACE_SCATTERED}): their use of the night. */
    synchronized void scatter(String trickster, String place) {
        teleports.computeIfAbsent(trickster, key -> new ArrayList<>()).add(new GameView.PlaceUse(day, place));
    }

    /** Every place gained seats: {@code extraCapacity} since the start ({@code PLACES_ENLARGED}). */
    synchronized void enlargePlaces(int extraCapacity, Instant at) {
        this.extraCapacity = extraCapacity;
        log.add(GameView.LogEntry.placesEnlarged(at, phase, day, extraCapacity));
    }

    /** The living players of {@code from} see where {@code player} goes, until {@code player} may move again. */
    private void witnessDeparture(String player, String from, String to, Instant at) {
        departures.values().removeIf(old -> !old.departure().until().isAfter(at));
        departures.remove(player);
        if (from == null) {
            return;
        }
        Set<String> witnesses = new HashSet<>();
        positions.forEach((other, place) -> {
            if (!other.equals(player) && place.equals(from) && isAlive(other)) {
                witnesses.add(other);
            }
        });
        if (!witnesses.isEmpty()) {
            departures.put(player, new GameView.WitnessedDeparture(
                    new GameView.Departure(player, from, to, at.plus(moveCooldown)), witnesses));
        }
    }

    /** Counts the living players of {@code places} again in the lists of loners and the headcounts of the night. */
    private void recount(String... places) {
        if (loners.isEmpty() && headcounts.isEmpty()) {
            return;
        }
        for (String place : places) {
            if (place == null) {
                continue;
            }
            int count = occupancy(place);
            loners.replaceAll((spotter, list) -> list.with(place, count == 1));
            headcounts.replaceAll((counter, headcount) -> headcount.with(place, count));
        }
    }

    /** Living players on {@code place}. */
    private int occupancy(String place) {
        int count = 0;
        for (Map.Entry<String, String> entry : positions.entrySet()) {
            if (place.equals(entry.getValue()) && Boolean.TRUE.equals(alive.get(entry.getKey()))) {
                count++;
            }
        }
        return count;
    }

    /** Day became night, or night became day, at {@code at}. */
    synchronized void changePhase(Phase phase, int day, Instant at) {
        this.phase = phase;
        this.day = day;
        this.phaseStartedAt = at;
        // Moves are counted per phase (the cooldown goes on across the change).
        movesThisPhase.clear();
        // Votes only last a day (VOTE_RESULT already cleared them, unless it was lost).
        votes.clear();
        tied = List.of();
        skipVoters.clear();
        // The places of the loners and the headcounts are only worth the night they were asked.
        loners.clear();
        headcounts.clear();
        log.add(GameView.LogEntry.of(at, GameView.LogEntry.PHASE_CHANGED, phase, day));
        if (phase == Phase.DAY && day >= FIRST_VOTE_DAY) {
            log.add(GameView.LogEntry.of(at, GameView.LogEntry.VOTE_STARTED, phase, day));
        }
    }

    /**
     * The first day whose vote eliminates a player (the vote of day 1 elects the mayor). Mirrors the rule of the core, to
     * announce the opening of the vote.
     */
    static final int FIRST_VOTE_DAY = 2;

    synchronized void end(String winningTeam, List<String> winners, Instant at) {
        status = GameStatus.ENDED;
        overSince = at;
        this.winningTeam = winningTeam;
        this.winners = winners == null ? List.of() : List.copyOf(winners);
        log.add(GameView.LogEntry.end(at, phase, day, winningTeam, this.winners));
    }

    /** What to keep of the game, once it ended. */
    synchronized FinishedGame finished(Instant endedAt) {
        List<FinishedGame.Player> players = new ArrayList<>(roles.size());
        roles.forEach((player, role) -> {
            boolean survived = Boolean.TRUE.equals(alive.get(player));
            players.add(new FinishedGame.Player(role, baseTeams.get(player), teams.get(player), survived,
                    winners.contains(player), survived ? null : deathCauses.get(player)));
        });
        return new FinishedGame(id, mapName, createdAt, endedAt, day, phase,
                phaseDuration == null ? null : phaseDuration.toSeconds(), moveCooldown.toSeconds(),
                !couples.isEmpty() && !roles.containsValue(CUPID_ROLE), winningTeam, List.copyOf(players));
    }

    synchronized void interrupt(String reason, Instant at) {
        if (status == GameStatus.RUNNING) {
            status = GameStatus.INTERRUPTED;
            overSince = at;
            interruptionReason = reason;
            log.add(GameView.LogEntry.interruption(at, phase, day, reason));
        }
    }

    /** Who hears whom, see {@link VoiceGroups}; nobody once the game is over. */
    synchronized VoiceGroups voiceGroups() {
        if (status != GameStatus.RUNNING) {
            return new VoiceGroups(id, Map.of(), Set.of());
        }
        Map<String, Set<String>> inPlay = new LinkedHashMap<>();
        Set<String> dead = new HashSet<>();
        alive.forEach((player, living) -> {
            String place = positions.get(player);
            if (living && place != null) {
                inPlay.computeIfAbsent("place:" + place, key -> new HashSet<>()).add(player);
            } else if (living || corpses.containsKey(player) || deathAbilityOf(player) != null) {
                // A dead hunter who may still shoot does not hear the dead: they would tell them whom to shoot.
                inPlay.put("alone:" + player, Set.of(player));
            } else {
                dead.add(player);
            }
        });
        return new VoiceGroups(id, inPlay, dead);
    }

    synchronized GameView view() {
        List<GameView.PlayerView> players = new ArrayList<>(roles.size());
        roles.forEach((player, role) -> {
            PlayerProfile profile = profiles.get(player);
            Integer speed = speedOf(player);
            Integer movesLeft = speed == null ? null : Math.max(0, speed - movesThisPhase.getOrDefault(player, 0));
            Instant lastMove = lastMoves.get(player);
            players.add(new GameView.PlayerView(player, profile.name(), profile.avatarUrl(), role, teams.get(player),
                    alive.get(player), positions.get(player), killers.get(player), deathCauses.get(player),
                    votes.containsKey(player), votes.get(player), speed, movesLeft,
                    lastMove == null ? null : lastMove.plus(moveCooldown),
                    revealed.contains(player) && Boolean.TRUE.equals(alive.get(player)),
                    lostAbilities.getOrDefault(player, List.of()), gainedAbilities.getOrDefault(player, List.of())));
        });
        Instant phaseEndsAt = status == GameStatus.RUNNING && phaseDuration != null && phaseStartedAt != null
                ? phaseStartedAt.plus(phaseDuration) : null;
        return new GameView(id, status, mapName, phase, day,
                phaseDuration == null ? 0 : phaseDuration.toSeconds(), moveCooldown.toSeconds(), phaseEndsAt,
                List.copyOf(players), List.copyOf(voteResults), compositionVisible, rolesInPlay(), winningTeam,
                winners, interruptionReason, createdBy, createdAt, List.copyOf(log), secrets(),
                List.copyOf(corpses.values()),
                fullPlaces(), List.of(), revision, new GameView.Secrecy(copyOfHiddenDeaths(), fullAround(), pack,
                        coupleSight(), List.copyOf(departures.values()), Set.copyOf(skipVoters)), null, teamsVisible, teamsInPlay(),
                extraCapacity, null, status == GameStatus.RUNNING ? new GameView.PhaseSkip(false) : null,
                mayor == null ? null : new GameView.Mayor(mayor, tied, status == GameStatus.RUNNING ? successionEndsAt : null));
    }

    /** For each member of a couple, its lovers. */
    private Map<String, Set<String>> coupleSight() {
        Map<String, Set<String>> sight = new HashMap<>();
        coupleOf.forEach((member, number) -> sight.put(member, Set.copyOf(couples.get(number).lovers())));
        return Collections.unmodifiableMap(sight);
    }

    /**
     * What {@code player} knows of their couple: the one they are in, otherwise the last one they were in (a member
     * released when the couple broke still remembers it); {@code null} if they were never in one.
     */
    private GameView.CoupleSecrets coupleSecretsOf(String player) {
        Integer number = coupleOf.get(player);
        if (number == null) {
            for (Map.Entry<Integer, CoupleState> entry : couples.entrySet()) {
                CoupleState couple = entry.getValue();
                if (couple.lovers().contains(player) || couple.members().contains(player)) {
                    number = entry.getKey();
                }
            }
        }
        CoupleState couple = number == null ? null : couples.get(number);
        if (couple == null) {
            return null;
        }
        boolean lover = couple.lovers().contains(player);
        return new GameView.CoupleSecrets(number, couple.lovers(), lover ? couple.partnerOf(player) : null,
                couple.broken()[0], lover ? couple.messages() : List.of());
    }

    /** The ability the dead {@code player} may still use, and until when; {@code null} if none (or too late). */
    private GameView.DeathAbility deathAbilityOf(String player) {
        PendingDeathAbility pending = deathAbilities.get(player);
        if (pending == null || status != GameStatus.RUNNING || Boolean.TRUE.equals(alive.get(player))) {
            return null;
        }
        int phasesLeft = pending.phaseIndex() + 2 - phaseIndex(phase, day);
        if (phasesLeft <= 0) {
            return null;
        }
        Instant until = phaseDuration == null || phaseStartedAt == null ? null
                : phaseStartedAt.plus(phaseDuration.multipliedBy(phasesLeft));
        return new GameView.DeathAbility(pending.ability(), until);
    }

    private Map<String, Set<String>> copyOfHiddenDeaths() {
        Map<String, Set<String>> copy = new LinkedHashMap<>();
        hiddenDeaths.forEach((dead, knowers) -> copy.put(dead, Set.copyOf(knowers)));
        return Collections.unmodifiableMap(copy);
    }

    /** The places of the map holding as many living players as they can for now, in map order. */
    private List<String> fullPlaces() {
        if (map == null || map.nodes() == null) {
            return List.of();
        }
        return map.nodes().stream()
                .filter(node -> occupancy(node.name()) >= node.capacity() + extraCapacity)
                .map(GameMap.Node::name)
                .toList();
    }

    /** For each place, the full places linked to it. */
    private Map<String, List<String>> fullAround() {
        if (map == null || map.edges() == null) {
            return Map.of();
        }
        Set<String> full = new HashSet<>(fullPlaces());
        Map<String, List<String>> around = new HashMap<>();
        for (List<String> edge : map.edges()) {
            if (edge == null || edge.size() != 2) {
                continue;
            }
            String a = edge.get(0);
            String b = edge.get(1);
            if (full.contains(b)) {
                around.computeIfAbsent(a, key -> new ArrayList<>()).add(b);
            }
            if (full.contains(a)) {
                around.computeIfAbsent(b, key -> new ArrayList<>()).add(a);
            }
        }
        around.replaceAll((place, list) -> List.copyOf(list));
        return Collections.unmodifiableMap(around);
    }

    /** What each player learnt with their abilities, in the order of the players. */
    private Map<String, GameView.PlayerSecrets> secrets() {
        Map<String, GameView.PlayerSecrets> result = new LinkedHashMap<>();
        roles.keySet().forEach(player -> {
            List<GameView.RoleSight> seen = seenRoles.get(player);
            List<GameView.Protection> guarded = protections.get(player);
            GameView.Loners spotted = loners.get(player);
            GameView.Headcount headcount = headcounts.get(player);
            List<GameView.AbilityUse> killed = kills.get(player);
            List<GameView.AbilityUse> revived = revivals.get(player);
            List<GameView.MarkSense> sensed = sensedMarks.get(player);
            GameView.DeathAbility deathAbility = deathAbilityOf(player);
            List<GameView.AbilityUse> shot = shots.get(player);
            List<GameView.RoleSight> guessed = guesses.get(player);
            List<GameView.AbilityUse> preyed = preys.get(player);
            List<GameView.PlaceUse> teleported = teleports.get(player);
            Integer armed = armedInfections.get(player);
            Integer infected = infections.get(player);
            GameView.Pairing pairing = pairings.get(player);
            GameView.CoupleSecrets couple = coupleSecretsOf(player);
            if (seen != null || guarded != null || spotted != null || killed != null || revived != null
                    || sensed != null || deathAbility != null || shot != null || guessed != null || preyed != null
                    || armed != null || infected != null || pairing != null || couple != null
                    || teleported != null || headcount != null) {
                result.put(player, new GameView.PlayerSecrets(seen, guarded, spotted, killed, revived, sensed,
                        deathAbility, shot, guessed, preyed, armed, infected, pairing, couple, teleported, headcount));
            }
        });
        return Collections.unmodifiableMap(result);
    }

    /** Speed of the player during the current phase, {@code null} if the core did not give it. */
    private Integer speedOf(String player) {
        Integer speed = speeds.get(player);
        if (speed == null) {
            return null;
        }
        return phase == Phase.NIGHT && nightRunners.contains(player) ? speed + 1 : speed;
    }

    /**
     * Number of living players of each team, the teams sorted by name, by the team of their role: a couple or an
     * infection does not show, and neither does a secret death.
     */
    private Map<String, Integer> teamsInPlay() {
        Map<String, Integer> counts = new TreeMap<>();
        roles.keySet().forEach(player -> {
            String team = baseTeams.get(player);
            if (team != null && (Boolean.TRUE.equals(alive.get(player)) || hiddenDeaths.containsKey(player))) {
                counts.merge(team, 1, Integer::sum);
            }
        });
        return Collections.unmodifiableMap(counts);
    }

    /** Number of living players of each role, the roles sorted by name (a role nobody alive has is left out). */
    private Map<String, Integer> rolesInPlay() {
        Map<String, Integer> counts = new TreeMap<>();
        roles.forEach((player, role) -> {
            // A secret death does not show in the count.
            if (role != null && (Boolean.TRUE.equals(alive.get(player)) || hiddenDeaths.containsKey(player))) {
                counts.merge(role, 1, Integer::sum);
            }
        });
        return Collections.unmodifiableMap(new LinkedHashMap<>(counts));
    }
}
