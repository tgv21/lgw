package com.lgw.backend.game;

import com.lgw.backend.auth.CurrentUser;
import com.lgw.backend.auth.DiscordUser;
import com.lgw.backend.game.GameExceptions.NotAllowedException;
import com.lgw.backend.map.GameMap;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Games, refereed by the core.
 *
 * <ul>
 *   <li>{@code POST /api/games}: sends a configuration to the core, which starts the game → 201. Players
 *       normally start games from a lobby ({@code POST /api/lobbies/{id}/start}); this one is for tools.</li>
 *   <li>{@code GET /api/games}, {@code GET /api/games/{id}}: state of the games (teams, positions, winners)</li>
 *   <li>{@code GET /api/games/{id}/map}: the map set of the game (places, links, spawn points)</li>
 *   <li>{@code POST /api/games/{id}/kills}: the logged-in player kills another player → 200</li>
 *   <li>{@code POST /api/games/{id}/moves}: the logged-in player moves to an adjacent place → 200</li>
 * </ul>
 * While a game runs, a player only sees their own team (a werewolf also sees the other werewolves) and the
 * players on the same place as them, see {@link GameView#visibleTo(String)}. Without a logged-in user (dev
 * profile, no dev login header), everything is shown and any player can be moved: handy for
 * {@code http/games.http} and the tests.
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
     * @param playerId    the player who moves: optional, the logged-in player (required without one)
     * @param destination a place adjacent to the player's current place
     */
    public record MoveRequest(String playerId, @NotBlank String destination) {
    }

    private final GameService games;

    public GameController(GameService games) {
        this.games = games;
    }

    @PostMapping
    public ResponseEntity<GameView> create(@Valid @RequestBody CreateGameRequest request,
                                           @CurrentUser(required = false) DiscordUser user) {
        GameView game = games.createGame(request.map(), request.players(), request.teams(), idOf(user));
        return ResponseEntity.created(URI.create("/api/games/" + game.id())).body(game.visibleTo(idOf(user)));
    }

    @GetMapping
    public List<GameView> list(@CurrentUser(required = false) DiscordUser user) {
        return games.listGames().stream().map(game -> game.visibleTo(idOf(user))).toList();
    }

    @GetMapping("/{gameId}")
    public GameView get(@PathVariable String gameId, @CurrentUser(required = false) DiscordUser user) {
        return games.getGame(gameId).visibleTo(idOf(user));
    }

    @GetMapping("/{gameId}/map")
    public GameMap map(@PathVariable String gameId) {
        return games.getGameMap(gameId);
    }

    @PostMapping("/{gameId}/kills")
    public GameView kill(@PathVariable String gameId, @Valid @RequestBody KillRequest request,
                         @CurrentUser(required = false) DiscordUser user) {
        return games.killPlayer(gameId, idOf(user), request.target()).visibleTo(idOf(user));
    }

    @PostMapping("/{gameId}/moves")
    public GameView move(@PathVariable String gameId, @Valid @RequestBody MoveRequest request,
                         @CurrentUser(required = false) DiscordUser user) {
        String player;
        if (user != null) {
            if (request.playerId() != null && !request.playerId().equals(user.id())) {
                throw new NotAllowedException("you can only move yourself");
            }
            player = user.id();
        } else if (request.playerId() != null && !request.playerId().isBlank()) {
            player = request.playerId();
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "playerId is required");
        }
        return games.movePlayer(gameId, player, request.destination()).visibleTo(idOf(user));
    }

    private static String idOf(DiscordUser user) {
        return user == null ? null : user.id();
    }
}
