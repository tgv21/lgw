package com.lgw.backend.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lgw.backend.config.SecurityConfig;
import com.lgw.backend.core.CoreUnavailableException;
import com.lgw.backend.game.GameExceptions.EventRejectedException;
import com.lgw.backend.game.GameExceptions.GameNotFoundException;
import com.lgw.backend.game.GameExceptions.GameRejectedException;
import com.lgw.backend.map.GameMap;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.lgw.backend.live.LiveUpdates;
import com.lgw.backend.live.VoicePresence;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@WebMvcTest(controllers = GameController.class, properties = "lgw.admins=root, moderator")
@Import({SecurityConfig.class, GameExceptionHandler.class, VoicePresence.class})
@ActiveProfiles("test")
class GameControllerTest {

    private static final GameView RUNNING = new GameView("g1", GameStatus.RUNNING, "hamlet", Phase.DAY, 1, 120,
            Instant.parse("2026-12-20T12:02:00Z"),
            List.of(new GameView.PlayerView("alice", "alice", null, "villager", "VILLAGER", true, "barn", null),
                    new GameView.PlayerView("carol", "carol", null, "werewolf", "WEREWOLF", true, "chapel", null)),
            List.of(), true, Map.of("villager", 1, "werewolf", 1), null, null, null, "42",
            Instant.parse("2026-12-20T12:00:00Z"));

    private static final String CREATE_BODY = """
            {"map":"hamlet","players":["alice","carol"],"roles":{"villager":1,"werewolf":1}}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private GameService games;

    @MockitoBean
    private LiveUpdates live;

    @Autowired
    private VoicePresence voice;

    /** A logged-in administrator (see {@code lgw.admins}). */
    private static RequestPostProcessor admin() {
        return oauth2Login().attributes(attrs -> {
            attrs.put("sub", "root");
            attrs.put("id", "root");
        });
    }

    private static RequestPostProcessor player() {
        return oauth2Login().attributes(attrs -> {
            attrs.put("sub", "alice");
            attrs.put("id", "alice");
        });
    }

    /** Carol, the werewolf of {@link #RUNNING}. */
    private static RequestPostProcessor werewolf() {
        return oauth2Login().attributes(attrs -> {
            attrs.put("sub", "carol");
            attrs.put("id", "carol");
        });
    }

    // --- Voice ---

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD) // the voice stays known otherwise
    void theGameTellsWhoIsInVoiceOnceKnown() throws Exception {
        when(games.getGame("g1")).thenReturn(RUNNING);
        mvc.perform(get("/api/games/g1").with(player())).andExpect(jsonPath("$.inVoice").value(nullValue()));

        voice.update(Set.of("carol", "stranger"));
        mvc.perform(get("/api/games/g1").with(player()))
                .andExpect(jsonPath("$.inVoice.length()").value(1))
                .andExpect(jsonPath("$.inVoice[0]").value("carol"));
    }

    // --- Marks ---

    @Test
    void aWerewolfSeesTheMarksOfTheNight() throws Exception {
        when(games.getGame("g1")).thenReturn(RUNNING);
        when(games.getMarks("g1")).thenReturn(new GameMarks("g1", Phase.NIGHT, 1, Map.of("alice", List.of("carol"))));

        mvc.perform(get("/api/games/g1/marks").with(werewolf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameId").value("g1"))
                .andExpect(jsonPath("$.phase").value("NIGHT"))
                .andExpect(jsonPath("$.day").value(1))
                .andExpect(jsonPath("$.marks.alice[0]").value("carol"));
    }

    @Test
    void theOtherPlayersDoNotSeeTheMarks() throws Exception {
        when(games.getGame("g1")).thenReturn(RUNNING);

        mvc.perform(get("/api/games/g1/marks").with(player()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("only the werewolves see the marks"));
        verify(games, never()).getMarks(any());
    }

    @Test
    void theMarksOfAnOverGameAnswer409() throws Exception {
        when(games.getGame("g1")).thenReturn(RUNNING);
        when(games.getMarks("g1")).thenThrow(new EventRejectedException("game is over"));

        mvc.perform(get("/api/games/g1/marks").with(werewolf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("game is over"));
    }

    @Test
    void theMarksOfAnUnknownGameAnswer404() throws Exception {
        when(games.getGame("nope")).thenThrow(new GameNotFoundException("nope"));

        mvc.perform(get("/api/games/nope/marks").with(werewolf())).andExpect(status().isNotFound());
    }

    // --- Creation ---

    @Test
    void createGameAnswers201WithTheGame() throws Exception {
        when(games.createGame(eq("hamlet"), eq(List.of("alice", "carol")), eq(Map.of("villager", 1, "werewolf", 1)), eq(120),
                eq(20), anyString(), isNull(), eq(true)))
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
                .andExpect(jsonPath("$.players[0].role").value("villager"))
                .andExpect(jsonPath("$.players[1].role").doesNotExist())
                .andExpect(jsonPath("$.phase").value("DAY"))
                .andExpect(jsonPath("$.day").value(1))
                .andExpect(jsonPath("$.phaseEndsAt").value("2026-12-20T12:02:00Z"))
                .andExpect(jsonPath("$.players[1].position").doesNotExist());
    }

    @Test
    void rejectedConfigurationAnswers422WithTheReason() throws Exception {
        when(games.createGame(any(), any(), any(), anyInt(), anyInt(), any(), any(), anyBoolean())).thenThrow(new GameRejectedException("at least 2 teams are required"));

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
                                {"map":"","players":[],"roles":{}}
                                """))
                .andExpect(status().isBadRequest());

        verify(games, never()).createGame(any(), any(), any(), anyInt(), anyInt(), any(), any(), anyBoolean());
    }

    private static String bodyWith(String settings) {
        return """
                {"map":"hamlet","players":["alice","carol"],"roles":{"villager":1,"werewolf":1},%s}
                """.formatted(settings);
    }

    @Test
    void createGameUsesTheMoveCooldownOfTheRequest() throws Exception {
        when(games.createGame(any(), any(), any(), eq(60), eq(60), anyString(), isNull(), eq(true)))
                .thenReturn(RUNNING);

        mvc.perform(post("/api/games").with(player()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(bodyWith("\"phaseDurationSeconds\":60,\"moveCooldownSeconds\":60")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.moveCooldownSeconds").value(20)); // as the game says, here the default one
    }

    @Test
    void aMoveCooldownOutOfBoundsAnswers400WithoutCallingTheCore() throws Exception {
        mvc.perform(post("/api/games").with(player()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(bodyWith("\"moveCooldownSeconds\":0")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.moveCooldownSeconds").value("must be at least 1 second"));
        // Without a chosen phase duration, the default one (120 s) is the maximum.
        mvc.perform(post("/api/games").with(player()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(bodyWith("\"moveCooldownSeconds\":121")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("moveCooldownSeconds must be at most 120 seconds (the duration of a phase)"));

        verify(games, never()).createGame(any(), any(), any(), anyInt(), anyInt(), any(), any(), anyBoolean());
    }

    @Test
    void unavailableCoreAnswers503() throws Exception {
        when(games.createGame(any(), any(), any(), anyInt(), anyInt(), any(), any(), anyBoolean())).thenThrow(new CoreUnavailableException("Cannot reach the core"));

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

    // --- Abilities ---

    @Test
    void theLoggedInPlayerUsesTheirAbility() throws Exception {
        when(games.useAbility("g1", "alice", "MARK", "carol")).thenReturn(RUNNING);

        mvc.perform(post("/api/games/g1/abilities").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"ability":"MARK","target":"carol"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("g1"));
        verify(games).useAbility("g1", "alice", "MARK", "carol");
    }

    @Test
    void theLoggedInPlayerReportsACorpseOfTheirPlace() throws Exception {
        when(games.reportCorpse("g1", "alice", "carol")).thenReturn(RUNNING);

        mvc.perform(post("/api/games/g1/reports").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"corpse":"carol"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("g1"));
        verify(games).reportCorpse("g1", "alice", "carol");
    }

    @Test
    void reportingWithoutACorpseHereAnswers409AndAsAnotherPlayer403() throws Exception {
        when(games.reportCorpse("g1", "alice", "carol"))
                .thenThrow(new EventRejectedException("no corpse of this player on your place"));

        mvc.perform(post("/api/games/g1/reports").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"corpse":"carol"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("no corpse of this player on your place"));
        mvc.perform(post("/api/games/g1/reports").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"playerId":"bob","corpse":"carol"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void abilityRejectedByTheRefereeAnswers409() throws Exception {
        when(games.useAbility("g1", "alice", "MARK", "carol"))
                .thenThrow(new EventRejectedException("MARK can only be used at night"));

        mvc.perform(post("/api/games/g1/abilities").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"ability":"MARK","target":"carol"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("MARK can only be used at night"));
    }

    @Test
    void usingTheAbilityOfAnotherPlayerAnswers403() throws Exception {
        mvc.perform(post("/api/games/g1/abilities").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"playerId":"carol","ability":"MARK","target":"alice"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("you can only use your own abilities"));
        verify(games, never()).useAbility(any(), any(), any(), any());
    }

    @Test
    void abilityWithoutNameAnswers400() throws Exception {
        mvc.perform(post("/api/games/g1/abilities").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"target":"carol"}
                                """))
                .andExpect(status().isBadRequest());
        verify(games, never()).useAbility(any(), any(), any(), any());
    }

    @Test
    void abilityNotAllowedAnswers403() throws Exception {
        when(games.useAbility("g1", "alice", "MARK", "carol"))
                .thenThrow(new GameExceptions.NotAllowedException("dead players cannot use abilities"));

        mvc.perform(post("/api/games/g1/abilities").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"ability":"MARK","target":"carol"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Not allowed"))
                .andExpect(jsonPath("$.detail").value("dead players cannot use abilities"));
    }

    // --- Admin kills ---

    @Test
    void anAdministratorKillsAPlayer() throws Exception {
        when(games.killPlayer("g1", "carol")).thenReturn(RUNNING);

        mvc.perform(post("/api/games/g1/kills").with(admin()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"target":"carol"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("g1"));
        verify(games).killPlayer("g1", "carol");
    }

    @Test
    void aPlayerCannotUseTheAdminKill() throws Exception {
        mvc.perform(post("/api/games/g1/kills").with(player()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"target":"carol"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("only an administrator")));
        verify(games, never()).killPlayer(any(), any());
    }

    @Test
    void killRejectedByTheRefereeAnswers409() throws Exception {
        when(games.killPlayer("g1", "carol")).thenThrow(new EventRejectedException("player is already dead"));

        mvc.perform(post("/api/games/g1/kills").with(admin()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"target":"carol"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("player is already dead"));
    }

    @Test
    void killWithoutTargetAnswers400() throws Exception {
        mvc.perform(post("/api/games/g1/kills").with(admin()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        verify(games, never()).killPlayer(any(), any());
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

    // --- Live updates ---

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void eventsStreamTheGameAsThePlayerSeesIt() throws Exception {
        when(games.findGame("g1")).thenReturn(Optional.of(RUNNING));
        when(live.subscribe(eq("game:g1"), any())).thenReturn(new SseEmitter());

        mvc.perform(get("/api/games/g1/events").with(player()).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted());

        ArgumentCaptor<Supplier> snapshot = ArgumentCaptor.forClass(Supplier.class);
        verify(live).subscribe(eq("game:g1"), snapshot.capture());
        GameView seen = ((Optional<GameView>) snapshot.getValue().get()).orElseThrow();
        // Sent with the time of the server, for the countdowns of the browser.
        assertThat(seen.serverTime()).isCloseTo(Instant.now(), within(1, ChronoUnit.MINUTES));
        assertThat(seen).usingRecursiveComparison().ignoringFields("serverTime").isEqualTo(RUNNING.visibleTo("alice"));
        assertThat(seen.players().get(1).role()).isNull(); // carol's role stays secret
    }

    @Test
    void eventsOfAnUnknownGameAnswer404() throws Exception {
        when(games.findGame("nope")).thenReturn(Optional.empty());

        mvc.perform(get("/api/games/nope/events").with(player()).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isNotFound());
        verify(live, never()).subscribe(any(), any());
    }

    @Test
    void gamesRequireLogin() throws Exception {
        mvc.perform(get("/api/games")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/games").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isUnauthorized());

        verify(games, never()).createGame(any(), any(), any(), anyInt(), anyInt(), any(), any(), anyBoolean());
    }

    @Test
    void createGameRequiresTheCsrfToken() throws Exception {
        mvc.perform(post("/api/games").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isForbidden());
    }
}
