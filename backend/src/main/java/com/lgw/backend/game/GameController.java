package com.lgw.backend.game;

import com.lgw.backend.auth.CurrentUser;
import com.lgw.backend.auth.DiscordUser;
import com.lgw.backend.game.GameExceptions.NotAllowedException;
import com.lgw.backend.live.LiveUpdates;
import com.lgw.backend.live.VoicePresence;
import com.lgw.backend.map.GameMap;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Games, refereed by the core.
 *
 * <ul>
 *   <li>{@code POST /api/games}: sends a configuration to the core, which starts the game → 201. Players
 *       normally start games from a lobby ({@code POST /api/lobbies/{id}/start}); this one is for tools.</li>
 *   <li>{@code GET /api/games}, {@code GET /api/games/{id}}: state of the games (phase, roles, positions,
 *       winners)</li>
 *   <li>{@code GET /api/games/{id}/events}: Server-Sent Events, the game as this player sees it at once and after
 *       each change (see {@link LiveUpdates}); 404 if unknown</li>
 *   <li>{@code GET /api/games/{id}/map}: the map set of the game (places, links, spawn points)</li>
 *   <li>{@code POST /api/games/{id}/moves}: the logged-in player moves to an adjacent place → 200</li>
 *   <li>{@code POST /api/games/{id}/abilities}: the logged-in player uses an ability of their role, e.g. a
 *       werewolf's {@code MARK} → 200 (with {@code secondTarget} for {@code PAIR}, {@code role} for {@code GUESS},
 *       {@code place} for {@code TELEPORT})</li>
 *   <li>{@code POST /api/games/{id}/couple-messages}: the logged-in lover writes to the other one → 200</li>
 *   <li>{@code POST /api/games/{id}/phase-skip}: the logged-in player votes to skip the phase, or withdraws their
 *       vote → 200; it ends at once when every living player voted</li>
 *   <li>{@code POST /api/games/{id}/tie-break}: the logged-in player, mayor, chooses who is eliminated on a tie → 200</li>
 *   <li>{@code POST /api/games/{id}/successor}: the logged-in player, dead mayor, names the next one → 200</li>
 *   <li>{@code GET /api/games/{id}/marks}: the marks of the werewolves during the current night, asked to the
 *       core ({@link GameMarks}). Only for the werewolves (403 for the other players); 409 once the game is
 *       over.</li>
 *   <li>{@code POST /api/games/{id}/kills}: administration command, kills a player whatever the phase → 200.
 *       Only for the administrators ({@code lgw.admins}: Discord ids), 403 for the other players.</li>
 * </ul>
 * While a game runs, a player only sees their own role (a werewolf also sees the other werewolves) and the
 * players on the same place as them, see {@link GameView#visibleTo(String)}. Without a logged-in user (dev
 * profile, no dev login header), everything is shown, any player can act and kill: handy for
 * {@code http/games.http} and the tests.
 * Errors are {@code application/problem+json}, see {@link GameExceptionHandler}.
 */
@RestController
@RequestMapping("/api/games")
public class GameController {

    /**
     * @param map                  name of the map set (see {@code GET /api/maps})
     * @param players              unique ids of the players
     * @param roles                number of players per role (see {@code GET /api/roles}): {@code villager},
     *                             {@code werewolf}
     * @param phaseDurationSeconds duration of a day and of a night; omitted: {@code lgw.game.phase-duration-seconds}
     * @param moveCooldownSeconds  minimum time between two moves of a player, from 1 to the duration of a phase;
     *                             omitted: {@code lgw.game.move-cooldown-seconds}
     */
    public record CreateGameRequest(
            @NotBlank String map,
            @NotEmpty List<@NotBlank String> players,
            @NotEmpty Map<@NotBlank String, @NotNull Integer> roles,
            @Min(value = GameService.MIN_PHASE_DURATION_SECONDS, message = "must be at least 60 seconds")
            Integer phaseDurationSeconds,
            Integer moveCooldownSeconds) {
    }

    /** @param target id of the player to kill */
    public record KillRequest(@NotBlank String target) {
    }

    /**
     * @param playerId    the player who moves: optional, the logged-in player (required without one)
     * @param destination a place adjacent to the player's current place
     */
    public record MoveRequest(String playerId, @NotBlank String destination) {
    }

    /**
     * @param playerId who reports; ignored when logged in (the logged-in player), required otherwise
     * @param corpse   the dead player whose corpse lies on their place
     */
    public record ReportRequest(String playerId, @NotBlank String corpse) {
    }

    /**
     * @param playerId the player who acts: optional, the logged-in player (required without one)
     * @param ability  name of the ability (see {@code GET /api/roles}), e.g. {@code MARK}
     * @param target   targeted player, if the ability needs one
     * @param secondTarget second targeted player: the second lover for {@code PAIR}
     * @param role     role named: for {@code GUESS}
     * @param place    place whose players are sent elsewhere: for {@code TELEPORT}
     */
    public record AbilityRequest(String playerId, @NotBlank String ability, String target, String secondTarget,
                                 String role, String place) {

        /** With one target at most. */
        public AbilityRequest(String playerId, String ability, String target) {
            this(playerId, ability, target, null, null, null);
        }
    }

    /**
     * @param playerId the lover who writes: optional, the logged-in player (required without one)
     * @param text     the message, at most 500 characters
     */
    public record CoupleMessageRequest(String playerId, @NotBlank String text) {
    }

    /**
     * @param playerId who votes: optional, the logged-in player (required without one)
     * @param skip     {@code true} to vote, {@code false} to withdraw the vote
     */
    public record PhaseSkipRequest(String playerId, @NotNull Boolean skip) {
    }

    /**
     * @param playerId the mayor who chooses: optional, the logged-in player (required without one)
     * @param target   the player chosen
     */
    public record MayorChoiceRequest(String playerId, @NotBlank String target) {
    }

    private final GameService games;
    private final LiveUpdates live;
    private final VoicePresence voice;
    private final int defaultPhaseDurationSeconds;
    private final int defaultMoveCooldownSeconds;
    private final Set<String> admins;

    /**
     * @param defaultPhaseDurationSeconds phase duration of the games created without one
     * @param defaultMoveCooldownSeconds  move cooldown of the games created without one
     * @param admins                      Discord ids allowed to use the administration commands
     */
    public GameController(GameService games, LiveUpdates live, VoicePresence voice,
                          @Value("${lgw.game.phase-duration-seconds:120}") int defaultPhaseDurationSeconds,
                          @Value("${lgw.game.move-cooldown-seconds:20}") int defaultMoveCooldownSeconds,
                          @Value("${lgw.admins:}") List<String> admins) {
        this.games = games;
        this.live = live;
        this.voice = voice;
        this.defaultPhaseDurationSeconds = defaultPhaseDurationSeconds;
        this.defaultMoveCooldownSeconds = defaultMoveCooldownSeconds;
        this.admins = admins.stream().map(String::trim).filter(id -> !id.isEmpty()).collect(Collectors.toSet());
    }

    @PostMapping
    public ResponseEntity<GameView> create(@Valid @RequestBody CreateGameRequest request,
                                           @CurrentUser(required = false) DiscordUser user) {
        int phaseDuration = request.phaseDurationSeconds() != null
                ? request.phaseDurationSeconds() : defaultPhaseDurationSeconds;
        int moveCooldown = MoveCooldown.resolve(request.moveCooldownSeconds(), defaultMoveCooldownSeconds,
                phaseDuration);
        GameView game = games.createGame(request.map(), request.players(), request.roles(), phaseDuration,
                moveCooldown, idOf(user), null, true);
        return ResponseEntity.created(URI.create("/api/games/" + game.id())).body(shown(game, idOf(user)));
    }

    @GetMapping
    public List<GameView> list(@CurrentUser(required = false) DiscordUser user) {
        return games.listGames().stream().map(game -> shown(game, idOf(user))).toList();
    }

    @GetMapping("/{gameId}")
    public GameView get(@PathVariable String gameId, @CurrentUser(required = false) DiscordUser user) {
        return shown(games.getGame(gameId), idOf(user));
    }

    @GetMapping(path = "/{gameId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> events(@PathVariable String gameId,
                                             @CurrentUser(required = false) DiscordUser user) {
        if (games.findGame(gameId).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        String viewer = idOf(user);
        return ResponseEntity.ok(live.subscribe(LiveUpdates.gameTopic(gameId),
                () -> games.findGame(gameId).map(game -> shown(game, viewer))));
    }

    @GetMapping("/{gameId}/map")
    public GameMap map(@PathVariable String gameId) {
        return games.getGameMap(gameId);
    }

    @GetMapping("/{gameId}/marks")
    public GameMarks marks(@PathVariable String gameId, @CurrentUser(required = false) DiscordUser user) {
        if (!games.getGame(gameId).showsMarksTo(idOf(user))) {
            throw new NotAllowedException("only the werewolves see the marks");
        }
        return games.getMarks(gameId);
    }

    @PostMapping("/{gameId}/kills")
    public GameView kill(@PathVariable String gameId, @Valid @RequestBody KillRequest request,
                         @CurrentUser(required = false) DiscordUser user) {
        if (user != null && !admins.contains(user.id())) {
            throw new NotAllowedException("only an administrator can kill a player this way;"
                    + " players use their abilities (POST /api/games/{id}/abilities)");
        }
        return shown(games.killPlayer(gameId, request.target()), idOf(user));
    }

    @PostMapping("/{gameId}/moves")
    public GameView move(@PathVariable String gameId, @Valid @RequestBody MoveRequest request,
                         @CurrentUser(required = false) DiscordUser user) {
        String player = actingPlayer(request.playerId(), user, "you can only move yourself");
        return shown(games.movePlayer(gameId, player, request.destination()), idOf(user));
    }

    @PostMapping("/{gameId}/abilities")
    public GameView useAbility(@PathVariable String gameId, @Valid @RequestBody AbilityRequest request,
                               @CurrentUser(required = false) DiscordUser user) {
        String player = actingPlayer(request.playerId(), user, "you can only use your own abilities");
        GameView game = request.secondTarget() == null && request.role() == null && request.place() == null
                ? games.useAbility(gameId, player, request.ability(), request.target())
                : games.useAbility(gameId, player, request.ability(), request.target(), request.secondTarget(),
                        request.role(), request.place());
        return shown(game, idOf(user));
    }

    /** A living lover writes to the other one, on the chat of their couple. */
    @PostMapping("/{gameId}/couple-messages")
    public GameView sendCoupleMessage(@PathVariable String gameId, @Valid @RequestBody CoupleMessageRequest request,
                                      @CurrentUser(required = false) DiscordUser user) {
        String player = actingPlayer(request.playerId(), user, "you can only write as yourself");
        return shown(games.sendCoupleMessage(gameId, player, request.text()), idOf(user));
    }

    /** An anonymous vote to skip the rest of the phase, or its withdrawal. */
    @PostMapping("/{gameId}/phase-skip")
    public GameView voteToSkipPhase(@PathVariable String gameId, @Valid @RequestBody PhaseSkipRequest request,
                                    @CurrentUser(required = false) DiscordUser user) {
        String player = actingPlayer(request.playerId(), user, "you can only vote as yourself");
        return shown(games.voteToSkipPhase(gameId, player, request.skip()), idOf(user));
    }

    /** The mayor chooses who is eliminated when the vote is tied. */
    @PostMapping("/{gameId}/tie-break")
    public GameView breakTie(@PathVariable String gameId, @Valid @RequestBody MayorChoiceRequest request,
                             @CurrentUser(required = false) DiscordUser user) {
        String player = actingPlayer(request.playerId(), user, "you can only choose as yourself");
        return shown(games.breakTie(gameId, player, request.target()), idOf(user));
    }

    /** The dead mayor names their successor. */
    @PostMapping("/{gameId}/successor")
    public GameView nameSuccessor(@PathVariable String gameId, @Valid @RequestBody MayorChoiceRequest request,
                                  @CurrentUser(required = false) DiscordUser user) {
        String player = actingPlayer(request.playerId(), user, "you can only choose as yourself");
        return shown(games.nameSuccessor(gameId, player, request.target()), idOf(user));
    }

    /** Reports a corpse of the player's place: the death is announced to everybody. */
    @PostMapping("/{gameId}/reports")
    public GameView report(@PathVariable String gameId, @Valid @RequestBody ReportRequest request,
                           @CurrentUser(required = false) DiscordUser user) {
        String player = actingPlayer(request.playerId(), user, "you can only report as yourself");
        return shown(games.reportCorpse(gameId, player, request.corpse()), idOf(user));
    }

    /** The game as {@code viewer} sees it now, with who is in voice. */
    private GameView shown(GameView game, String viewer) {
        return game.visibleTo(viewer).sent(voice, Instant.now());
    }

    /** The logged-in player, who may only act as themselves; without one, the player named by the request. */
    private static String actingPlayer(String requested, DiscordUser user, String otherPlayerMessage) {
        if (user != null) {
            if (requested != null && !requested.equals(user.id())) {
                throw new NotAllowedException(otherPlayerMessage);
            }
            return user.id();
        }
        if (requested != null && !requested.isBlank()) {
            return requested;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "playerId is required");
    }

    private static String idOf(DiscordUser user) {
        return user == null ? null : user.id();
    }
}
