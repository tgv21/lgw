package com.lgw.backend.game;

import com.lgw.backend.map.GameMap;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Games, refereed by the core.
 *
 * <ul>
 *   <li>{@code POST /api/games}: sends a configuration to the core, which starts the game → 201</li>
 *   <li>{@code GET /api/games}, {@code GET /api/games/{id}}: state of the games (teams, positions, winners)</li>
 *   <li>{@code GET /api/games/{id}/map}: the map set of the game (places, links, spawn points)</li>
 *   <li>{@code POST /api/games/{id}/kills}: kills a player → 200</li>
 *   <li>{@code POST /api/games/{id}/moves}: moves a player to an adjacent place → 200</li>
 * </ul>
 * Errors are {@code application/problem+json}, see {@link GameExceptionHandler}.
 */
@RestController
@RequestMapping("/api/games")
public class GameController {

    /**
     * @param map     name of the map set (see {@code GET /api/maps})
     * @param players unique ids of the players
     * @param teams   number of players per team: {@code VILLAGER}, {@code WEREWOLF}
     */
    public record CreateGameRequest(
            @NotBlank String map,
            @NotEmpty List<@NotBlank String> players,
            @NotEmpty Map<@NotBlank String, @NotNull Integer> teams) {
    }

    /** @param target id of the player to kill */
    public record KillRequest(@NotBlank String target) {
    }

    /**
     * @param playerId    the player who moves
     * @param destination a place adjacent to the player's current place
     */
    public record MoveRequest(@NotBlank String playerId, @NotBlank String destination) {
    }

    private final GameService games;

    public GameController(GameService games) {
        this.games = games;
    }

    @PostMapping
    public ResponseEntity<GameView> create(@Valid @RequestBody CreateGameRequest request,
                                           @AuthenticationPrincipal OAuth2User principal) {
        GameView game = games.createGame(request.map(), request.players(), request.teams(),
                principal == null ? null : principal.getName());
        return ResponseEntity.created(URI.create("/api/games/" + game.id())).body(game);
    }

    @GetMapping
    public List<GameView> list() {
        return games.listGames();
    }

    @GetMapping("/{gameId}")
    public GameView get(@PathVariable String gameId) {
        return games.getGame(gameId);
    }

    @GetMapping("/{gameId}/map")
    public GameMap map(@PathVariable String gameId) {
        return games.getGameMap(gameId);
    }

    @PostMapping("/{gameId}/kills")
    public GameView kill(@PathVariable String gameId, @Valid @RequestBody KillRequest request) {
        return games.killPlayer(gameId, request.target());
    }

    @PostMapping("/{gameId}/moves")
    public GameView move(@PathVariable String gameId, @Valid @RequestBody MoveRequest request) {
        return games.movePlayer(gameId, request.playerId(), request.destination());
    }
}
