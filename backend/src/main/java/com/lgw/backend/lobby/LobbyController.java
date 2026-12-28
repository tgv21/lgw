package com.lgw.backend.lobby;

import com.lgw.backend.auth.CurrentUser;
import com.lgw.backend.auth.DiscordUser;
import com.lgw.backend.game.GameService;
import com.lgw.backend.live.LiveUpdates;
import com.lgw.backend.live.VoicePresence;
import com.lgw.backend.lobby.LobbyExceptions.LobbyNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Lobbies, where players gather before a game. Every endpoint needs a logged-in player (401 otherwise).
 *
 * <ul>
 *   <li>{@code POST /api/lobbies}: creates a lobby, the player becomes its host → 201</li>
 *   <li>{@code GET /api/lobbies}, {@code GET /api/lobbies/{id}}: the lobbies, with what prevents the start</li>
 *   <li>{@code GET /api/lobbies/events}: Server-Sent Events, the open lobbies at once and after each change of
 *       one of them</li>
 *   <li>{@code GET /api/lobbies/{id}/events}: Server-Sent Events, the lobby at once and after each change (see
 *       {@link LiveUpdates}); 404 if unknown. While no stream of a member is open, they leave the lobby after
 *       a grace delay (see {@link LobbyService#connect})</li>
 *   <li>{@code POST /api/lobbies/{id}/join}, {@code POST /api/lobbies/{id}/leave}</li>
 *   <li>{@code POST /api/lobbies/{id}/host}: the host hands the lobby over to another member</li>
 *   <li>{@code PUT /api/lobbies/{id}/settings}: the host changes the map, the roles, the phase duration and
 *       the move cooldown; 400 if one is out of bounds</li>
 *   <li>{@code POST /api/lobbies/{id}/start}: the host starts the game through the core</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/lobbies")
public class LobbyController {

    /**
     * @param map                  name of the map set (see {@code GET /api/maps})
     * @param roles                number of players per role (see {@code GET /api/roles}); omitted or
     *                             {@code null}: one werewolf per 4 players, the others villagers
     * @param phaseDurationSeconds duration of a day and of a night; omitted or {@code null}: the default one
     * @param moveCooldownSeconds  minimum time between two moves of a player, from 1 to the duration of a phase;
     *                             omitted or {@code null}: the default one
     * @param compositionVisible   whether the players see the roles still in play during the game; omitted or
     *                             {@code null}: visible
     * @param teamsVisible         whether they see how many players each team has, even if the composition is hidden;
     *                             omitted or {@code null}: no
     * @param randomTeams          players per team ({@code VILLAGER}, {@code WEREWOLF}, {@code SOLO}), to draw the roles
     *                             at the start without telling anybody, not even the host; omitted or {@code null}: not
     *                             drawn
     * @param balancedRoles        whether to draw a balanced composition at the start ({@code roles} and
     *                             {@code randomTeams} are then ignored); omitted or {@code null}: no
     * @param randomCouple         whether two players drawn at random are lovers from the start, without a cupid;
     *                             omitted or {@code null}: no
     * @param chattySeer           whether the seers of the game, if any, are chatty seers: what they see is announced to
     *                             everybody; omitted or {@code null}: no
     */
    public record SettingsRequest(@NotBlank String map, Map<@NotBlank String, @NotNull Integer> roles,
                                  @Min(value = GameService.MIN_PHASE_DURATION_SECONDS,
                                          message = "must be at least 60 seconds") Integer phaseDurationSeconds,
                                  Integer moveCooldownSeconds,
                                  Boolean compositionVisible,
                                  Boolean teamsVisible,
                                  Map<@NotBlank String, @NotNull Integer> randomTeams,
                                  Boolean balancedRoles,
                                  Boolean randomCouple,
                                  Boolean chattySeer) {

        Lobby.Settings toSettings() {
            return new Lobby.Settings(map, roles, phaseDurationSeconds, moveCooldownSeconds, compositionVisible,
                    teamsVisible, randomTeams, balancedRoles, randomCouple, chattySeer);
        }
    }

    /** @param memberId the member who becomes the host */
    public record HostRequest(@NotBlank String memberId) {
    }

    private final LobbyService lobbies;
    private final LiveUpdates live;
    private final VoicePresence voice;

    public LobbyController(LobbyService lobbies, LiveUpdates live, VoicePresence voice) {
        this.lobbies = lobbies;
        this.live = live;
        this.voice = voice;
    }

    @PostMapping
    public ResponseEntity<LobbyView> create(@Valid @RequestBody SettingsRequest request,
                                            @CurrentUser DiscordUser user) {
        LobbyView lobby = lobbies.create(user, request.toSettings());
        return ResponseEntity.created(URI.create("/api/lobbies/" + lobby.id())).body(shown(lobby, user));
    }

    @GetMapping
    public List<LobbyView> list(@CurrentUser DiscordUser user) {
        return visible(lobbies.list(), user);
    }

    @GetMapping(path = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter listEvents(@CurrentUser DiscordUser user) {
        return live.subscribe(LiveUpdates.LOBBIES_TOPIC, () -> Optional.of(visible(lobbies.list(), user)));
    }

    @GetMapping("/{lobbyId}")
    public LobbyView get(@PathVariable String lobbyId, @CurrentUser DiscordUser user) {
        return shown(lobbies.get(lobbyId), user);
    }

    @GetMapping(path = "/{lobbyId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> events(@PathVariable String lobbyId, @CurrentUser DiscordUser user) {
        if (find(lobbyId).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        // The stream also tells that the player has the lobby open: a member whose streams all closed leaves it.
        Runnable disconnected = lobbies.connect(lobbyId, user.id());
        return ResponseEntity.ok(live.subscribe(LiveUpdates.lobbyTopic(lobbyId),
                () -> find(lobbyId).map(lobby -> shown(lobby, user)), disconnected));
    }

    @PostMapping("/{lobbyId}/join")
    public LobbyView join(@PathVariable String lobbyId, @CurrentUser DiscordUser user) {
        return shown(lobbies.join(lobbyId, user), user);
    }

    /** 200 with the lobby, or 204 if the last member left and the lobby was deleted. */
    @PostMapping("/{lobbyId}/leave")
    public ResponseEntity<LobbyView> leave(@PathVariable String lobbyId, @CurrentUser DiscordUser user) {
        return lobbies.leave(lobbyId, user)
                .map(lobby -> ResponseEntity.ok(shown(lobby, user)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** The host hands the lobby over to another member. 403 if not the host, 409 if not a member. */
    @PostMapping("/{lobbyId}/host")
    public LobbyView transferHost(@PathVariable String lobbyId, @Valid @RequestBody HostRequest request,
                                  @CurrentUser DiscordUser user) {
        return shown(lobbies.transferHost(lobbyId, user, request.memberId()), user);
    }

    @PutMapping("/{lobbyId}/settings")
    public LobbyView settings(@PathVariable String lobbyId, @Valid @RequestBody SettingsRequest request,
                              @CurrentUser DiscordUser user) {
        return shown(lobbies.updateSettings(lobbyId, user, request.toSettings()), user);
    }

    @PostMapping("/{lobbyId}/start")
    public LobbyView start(@PathVariable String lobbyId, @CurrentUser DiscordUser user) {
        return shown(lobbies.start(lobbyId, user), user);
    }

    /** The lobby as {@code user} sees it, with who is in voice. */
    private LobbyView shown(LobbyView lobby, DiscordUser user) {
        return lobby.visibleTo(user.id()).withVoice(voice);
    }

    /** The lobbies as {@code user} sees them (hidden compositions: see {@link LobbyView#visibleTo}). */
    private static List<LobbyView> visible(List<LobbyView> lobbies, DiscordUser user) {
        return lobbies.stream().map(lobby -> lobby.visibleTo(user.id())).toList();
    }

    private Optional<LobbyView> find(String lobbyId) {
        try {
            return Optional.of(lobbies.get(lobbyId));
        } catch (LobbyNotFoundException e) {
            return Optional.empty();
        }
    }
}
