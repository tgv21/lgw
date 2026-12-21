package com.lgw.backend.game;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lgw.backend.config.SecurityConfig;
import com.lgw.backend.core.CoreUnavailableException;
import com.lgw.backend.game.GameExceptions.EventRejectedException;
import com.lgw.backend.game.GameExceptions.GameNotFoundException;
import com.lgw.backend.game.GameExceptions.GameRejectedException;
import com.lgw.backend.map.GameMap;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(GameController.class)
@Import({SecurityConfig.class, GameExceptionHandler.class})
@ActiveProfiles("test")
class GameControllerTest {

    private static final GameView RUNNING = new GameView("g1", GameStatus.RUNNING, "hamlet",
            List.of(new GameView.PlayerView("alice", "alice", null, "VILLAGER", true, "barn"),
                    new GameView.PlayerView("carol", "carol", null, "WEREWOLF", true, "chapel")),
            null, null, null, "42", Instant.parse("2026-12-20T12:00:00Z"));

    private static final String CREATE_BODY = """
            {"map":"hamlet","players":["alice","carol"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private GameService games;

    private static RequestPostProcessor player() {
        return oauth2Login().attributes(attrs -> {
            attrs.put("sub", "alice");
            attrs.put("id", "alice");
        });
    }

    // --- Creation ---

    @Test
    void createGameAnswers201WithTheGame() throws Exception {
        when(games.createGame(eq("hamlet"), eq(List.of("alice", "carol")), eq(Map.of("VILLAGER", 1, "WEREWOLF", 1)), anyString()))
                .thenReturn(RUNNING);

        mvc.perform(post("/api/games").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/games/g1"))
                .andExpect(jsonPath("$.id").value("g1"))
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.players[0].team").value("VILLAGER"))
                // alice does not see the team of carol while the game runs
                .andExpect(jsonPath("$.players[1].team").doesNotExist())
                .andExpect(jsonPath("$.players[1].alive").value(true))
                .andExpect(jsonPath("$.map").value("hamlet"))
                // nor where carol is: she is not on the same place
                .andExpect(jsonPath("$.players[1].position").doesNotExist());
    }

    @Test
    void rejectedConfigurationAnswers422WithTheReason() throws Exception {
        when(games.createGame(any(), any(), any(), any())).thenThrow(new GameRejectedException("at least 2 teams are required"));

        mvc.perform(post("/api/games").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("at least 2 teams are required"))
                .andExpect(jsonPath("$.title").value("Game configuration rejected by the core"));
    }

    @Test
    void invalidRequestAnswers400WithoutCallingTheCore() throws Exception {
        mvc.perform(post("/api/games").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"map":"","players":[],"teams":{}}
                                """))
                .andExpect(status().isBadRequest());

        verify(games, never()).createGame(any(), any(), any(), any());
    }

    @Test
    void unavailableCoreAnswers503() throws Exception {
        when(games.createGame(any(), any(), any(), any())).thenThrow(new CoreUnavailableException("Cannot reach the core"));

        mvc.perform(post("/api/games").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("Cannot reach the core"));
    }

    // --- Reading ---

    @Test
    void getGameAnswersTheGame() throws Exception {
        when(games.getGame("g1")).thenReturn(RUNNING);

        mvc.perform(get("/api/games/g1").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.players.length()").value(2));
    }

    @Test
    void unknownGameAnswers404() throws Exception {
        when(games.getGame("nope")).thenThrow(new GameNotFoundException("nope"));

        mvc.perform(get("/api/games/nope").with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Unknown game: nope"));
    }

    @Test
    void listGamesAnswersEveryGame() throws Exception {
        when(games.listGames()).thenReturn(List.of(RUNNING));

        mvc.perform(get("/api/games").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("g1"));
    }

    // --- Kills ---

    @Test
    void killAnswersTheUpdatedGame() throws Exception {
        when(games.killPlayer("g1", "alice", "carol")).thenReturn(RUNNING);

        mvc.perform(post("/api/games/g1/kills").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"target":"carol"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("g1"));
        verify(games).killPlayer("g1", "alice", "carol");
    }

    @Test
    void killRejectedByTheRefereeAnswers409() throws Exception {
        when(games.killPlayer("g1", "alice", "carol")).thenThrow(new EventRejectedException("player is already dead"));

        mvc.perform(post("/api/games/g1/kills").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"target":"carol"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("player is already dead"));
    }

    @Test
    void killWithoutTargetAnswers400() throws Exception {
        mvc.perform(post("/api/games/g1/kills").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        verify(games, never()).killPlayer(any(), any(), any());
    }

    // --- Moves ---

    @Test
    void moveAnswersTheUpdatedGame() throws Exception {
        when(games.movePlayer("g1", "alice", "well")).thenReturn(RUNNING);

        mvc.perform(post("/api/games/g1/moves").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"playerId":"alice","destination":"well"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("g1"));
        verify(games).movePlayer("g1", "alice", "well");
    }

    @Test
    void moveRejectedByTheRefereeAnswers409() throws Exception {
        when(games.movePlayer("g1", "alice", "chapel"))
                .thenThrow(new EventRejectedException("chapel is not adjacent to barn"));

        mvc.perform(post("/api/games/g1/moves").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"playerId":"alice","destination":"chapel"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("chapel is not adjacent to barn"));
    }

    @Test
    void theLoggedInPlayerMovesWithoutGivingTheirId() throws Exception {
        when(games.movePlayer("g1", "alice", "well")).thenReturn(RUNNING);

        mvc.perform(post("/api/games/g1/moves").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"destination":"well"}
                                """))
                .andExpect(status().isOk());
        verify(games).movePlayer("g1", "alice", "well");
    }

    @Test
    void movingAnotherPlayerAnswers403() throws Exception {
        mvc.perform(post("/api/games/g1/moves").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"playerId":"carol","destination":"well"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("you can only move yourself"));
        verify(games, never()).movePlayer(any(), any(), any());
    }

    @Test
    void killNotAllowedAnswers403() throws Exception {
        when(games.killPlayer("g1", "alice", "carol"))
                .thenThrow(new GameExceptions.NotAllowedException("dead players cannot kill"));

        mvc.perform(post("/api/games/g1/kills").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"target":"carol"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Not allowed"))
                .andExpect(jsonPath("$.detail").value("dead players cannot kill"));
    }

    @Test
    void moveWithoutDestinationAnswers400() throws Exception {
        mvc.perform(post("/api/games/g1/moves").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"playerId":"alice"}
                                """))
                .andExpect(status().isBadRequest());

        verify(games, never()).movePlayer(any(), any(), any());
    }

    // --- Map of a game ---

    @Test
    void gameMapAnswersTheStoredMap() throws Exception {
        when(games.getGameMap("g1")).thenReturn(new GameMap("hamlet", "A few houses", List.of(2),
                List.of(new GameMap.Node("barn", 2), new GameMap.Node("chapel", 2)),
                List.of(List.of("barn", "chapel")), Map.of(2, List.of("barn", "chapel"))));

        mvc.perform(get("/api/games/g1/map").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("hamlet"))
                .andExpect(jsonPath("$.nodes[0].name").value("barn"))
                .andExpect(jsonPath("$.nodes[0].capacity").value(2))
                .andExpect(jsonPath("$.edges[0][1]").value("chapel"))
                .andExpect(jsonPath("$.spawns['2'][0]").value("barn"));
    }

    // --- Security ---

    @Test
    void gamesRequireLogin() throws Exception {
        mvc.perform(get("/api/games")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/games").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isUnauthorized());

        verify(games, never()).createGame(any(), any(), any(), isNull());
    }

    @Test
    void createGameRequiresTheCsrfToken() throws Exception {
        mvc.perform(post("/api/games").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isForbidden());
    }
}
