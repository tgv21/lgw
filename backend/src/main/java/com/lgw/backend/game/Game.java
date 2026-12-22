package com.lgw.backend.game;

import com.lgw.backend.map.GameMap;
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
    /** Who voted during the current day, and against whom ({@code null} if the backend does not know). */
    private final Map<String, String> votes = new LinkedHashMap<>();
    /** The vote of each day that ended, oldest first. */
    private final List<GameView.VoteResultView> voteResults = new ArrayList<>();
    private final Duration phaseDuration;
    /** Whether the players see the roles still in play while the game runs (a setting of the backend only). */
    private final boolean compositionVisible;
    /** The announcements of the narrator, oldest first. */
    private final List<GameView.LogEntry> log = new ArrayList<>();
    /** Players killed because they left the game: their admin kill is sent, its answer not received yet. */
    private final Set<String> leaving = new HashSet<>();
    /** Speed of each player given by the core at the start (moves allowed per phase), when it said it. */
    private final Map<String, Integer> speeds = new LinkedHashMap<>();
    /** Players whose role moves one more time during the night ({@code NIGHT_SPEED}). */
    private final Set<String> nightRunners;
    /** Moves accepted for each player during the current phase. */
    private final Map<String, Integer> movesThisPhase = new HashMap<>();
    /** When the backend learnt the last accepted move of each player. */
    private final Map<String, Instant> lastMoves = new HashMap<>();
    /** Roles seen by each seer ({@code SEE}), oldest first. */
    private final Map<String, List<GameView.RoleSight>> seenRoles = new HashMap<>();
    /** Players protected by each bodyguard ({@code PROTECT}), oldest first. */
    private final Map<String, List<GameView.Protection>> protections = new HashMap<>();
    /** Last answer to {@code SPOT_LONERS} of each player, during the current night. */
    private final Map<String, GameView.Loners> loners = new HashMap<>();
    /** Living players whose role was announced to everybody (the village idiot spared by the vote). */
    private final Set<String> revealed = new HashSet<>();
    /** Abilities each player lost during the game (the revealed idiot loses {@code VOTE}). */
    private final Map<String, List<String>> lostAbilities = new HashMap<>();
    /** Place of the corpse of each dead player who left one, in the order they appeared. */
    private final Map<String, String> corpses = new LinkedHashMap<>();
    /** Players killed by each assassin ({@code ASSASSINATE}), oldest first. */
    private final Map<String, List<GameView.AbilityUse>> kills = new HashMap<>();
    /** Players brought back to life by each witch ({@code RESURRECT}), oldest first. */
    private final Map<String, List<GameView.AbilityUse>> revivals = new HashMap<>();

    private GameMap map;
    private GameStatus status = GameStatus.RUNNING;
    private Phase phase;
    private int day;
    private Instant phaseStartedAt;
    private String winningTeam;
    private List<String> winners;
    private String interruptionReason;

    /**
     * @param map         copy of the map set, or {@code null} if the stored maps were not loaded yet
     * @param playerOrder players in the order of the configuration (may be {@code null}: order of the roles)
     * @param start       roles, teams, starting places and phase given by the core
     * @param profiles    how each player is shown (may be {@code null} or partial: the id is shown)
     * @param compositionVisible whether the players see the roles still in play while the game runs
     */
    Game(String id, String createdBy, Instant createdAt, GameMap map, List<String> playerOrder, Start start,
         Map<String, PlayerProfile> profiles, boolean compositionVisible) {
        this.id = id;
        this.compositionVisible = compositionVisible;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.mapName = start.map();
        this.map = map;
        this.phase = start.phase();
        this.day = start.day();
        this.phaseDuration = start.phaseDuration();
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
        this.nightRunners = Set.copyOf(start.nightRunners());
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

    /**
     * How the core started a game ({@code GAME_CREATED}).
     *
     * @param roles        role of each player
     * @param teams        team of each player
     * @param speeds       speed of each player (moves allowed per phase); may be empty (older core)
     * @param positions    starting place of each player
     * @param nightRunners players whose role has {@code NIGHT_SPEED}: +1 speed during the night (the core does not
     *                     announce speed changes, the backend applies the rule of the role)
     */
    record Start(String map, Map<String, String> roles, Map<String, String> teams, Map<String, Integer> speeds,
                 Map<String, String> positions, Phase phase, int day, Duration phaseDuration,
                 Set<String> nightRunners) {

        Start {
            roles = roles == null ? Map.of() : roles;
            teams = teams == null ? Map.of() : teams;
            speeds = speeds == null ? Map.of() : speeds;
            positions = positions == null ? Map.of() : positions;
            phase = phase == null ? Phase.DAY : phase;
            nightRunners = nightRunners == null ? Set.of() : nightRunners;
        }
    }

    /**
     * Minimum time between two moves of a player, whatever their speed and across phase changes. Mirrors
     * {@code MovementRules.MOVE_COOLDOWN} of the core, which enforces it: the backend only shows it.
     */
    static final Duration MOVE_COOLDOWN = Duration.ofSeconds(20);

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
        boolean wasAlive = Boolean.TRUE.equals(alive.get(player));
        if ((cause == null || "ADMIN".equals(cause)) && killer == null && leaving.remove(player)) {
            cause = GameView.LEFT;
        }
        alive.replace(player, false);
        positions.remove(player);
        if (killer != null) {
            killers.put(player, killer);
            if ("ASSASSIN".equals(cause) && wasAlive) {
                kills.computeIfAbsent(killer, key -> new ArrayList<>()).add(new GameView.AbilityUse(day, player));
            }
        }
        if (cause != null) {
            deathCauses.put(player, cause);
        }
        // The core drops the vote of a player who dies during the day.
        votes.remove(player);
        if (wasAlive) {
            // Every death announces the role of the dead player.
            log.add(GameView.LogEntry.death(at, phase, day, player, cause, roles.get(player), teams.get(player)));
        }
    }

    /**
     * The player voted during the current day; a new vote replaces the previous one.
     *
     * @param target against whom, {@code null} if unknown (the core does not say it)
     */
    synchronized void vote(String voter, String target) {
        votes.put(voter, target);
    }

    /** The day is over: its votes are revealed, and the next day starts without votes. */
    synchronized void endVote(int day, Map<String, Integer> counts, String eliminated, Instant at) {
        Map<String, Integer> copy = Collections.unmodifiableMap(new LinkedHashMap<>(counts == null ? Map.of() : counts));
        voteResults.add(new GameView.VoteResultView(day, copy, eliminated));
        votes.clear();
        log.add(GameView.LogEntry.vote(at, phase, day, copy, eliminated));
    }

    /** A dead player left a corpse on {@code place} ({@code CORPSE_APPEARED}). */
    synchronized void addCorpse(String player, String place) {
        if (!Boolean.TRUE.equals(alive.get(player))) {
            corpses.put(player, place);
        }
    }

    /** The corpse of {@code player} disappeared ({@code CORPSE_REMOVED}). */
    synchronized void removeCorpse(String player) {
        corpses.remove(player);
    }

    /**
     * A witch brought a dead player back to life on {@code place} ({@code PLAYER_REVIVED}): their corpse is gone, and
     * their role, announced by their death, stays known to everybody.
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
        revealed.add(player);
        if (witch != null) {
            revivals.computeIfAbsent(witch, key -> new ArrayList<>()).add(new GameView.AbilityUse(day, player));
        }
        log.add(GameView.LogEntry.revived(at, phase, day, player, roles.get(player), teams.get(player)));
    }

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
            GameView.Loners own = loners.get(player);
            if (own != null) {
                // Warwick's own list is stale until the core answers again: the place he left is now empty, and the
                // one he reached holds him plus someone (no loner) or him alone (not shown to him). Neither is a loner
                // for him, so the answer to his move must not show them.
                loners.put(player, own.without(from, to));
            }
            movesThisPhase.merge(player, 1, Integer::sum);
            lastMoves.put(player, at);
        }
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
        // The places of the loners are only worth the night they were asked.
        loners.clear();
        log.add(GameView.LogEntry.of(at, GameView.LogEntry.PHASE_CHANGED, phase, day));
    }

    synchronized void end(String winningTeam, List<String> winners, Instant at) {
        status = GameStatus.ENDED;
        this.winningTeam = winningTeam;
        this.winners = winners == null ? List.of() : List.copyOf(winners);
        log.add(GameView.LogEntry.end(at, phase, day, winningTeam, this.winners));
    }

    synchronized void interrupt(String reason, Instant at) {
        if (status == GameStatus.RUNNING) {
            status = GameStatus.INTERRUPTED;
            interruptionReason = reason;
            log.add(GameView.LogEntry.interruption(at, phase, day, reason));
        }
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
                    lastMove == null ? null : lastMove.plus(MOVE_COOLDOWN),
                    revealed.contains(player) && Boolean.TRUE.equals(alive.get(player)),
                    lostAbilities.getOrDefault(player, List.of())));
        });
        Instant phaseEndsAt = status == GameStatus.RUNNING && phaseDuration != null && phaseStartedAt != null
                ? phaseStartedAt.plus(phaseDuration) : null;
        return new GameView(id, status, mapName, phase, day,
                phaseDuration == null ? 0 : phaseDuration.toSeconds(), phaseEndsAt,
                List.copyOf(players), List.copyOf(voteResults), compositionVisible, rolesInPlay(), winningTeam,
                winners, interruptionReason, createdBy, createdAt, List.copyOf(log), secrets(),
                corpses.entrySet().stream().map(entry -> new GameView.Corpse(entry.getKey(), entry.getValue())).toList());
    }

    /** What each player learnt with their abilities, in the order of the players. */
    private Map<String, GameView.PlayerSecrets> secrets() {
        Map<String, GameView.PlayerSecrets> result = new LinkedHashMap<>();
        roles.keySet().forEach(player -> {
            List<GameView.RoleSight> seen = seenRoles.get(player);
            List<GameView.Protection> guarded = protections.get(player);
            GameView.Loners spotted = loners.get(player);
            List<GameView.AbilityUse> killed = kills.get(player);
            List<GameView.AbilityUse> revived = revivals.get(player);
            if (seen != null || guarded != null || spotted != null || killed != null || revived != null) {
                result.put(player, new GameView.PlayerSecrets(seen, guarded, spotted, killed, revived));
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

    /** Number of living players of each role, the roles sorted by name (a role nobody alive has is left out). */
    private Map<String, Integer> rolesInPlay() {
        Map<String, Integer> counts = new TreeMap<>();
        roles.forEach((player, role) -> {
            if (role != null && Boolean.TRUE.equals(alive.get(player))) {
                counts.merge(role, 1, Integer::sum);
            }
        });
        return Collections.unmodifiableMap(new LinkedHashMap<>(counts));
    }
}
