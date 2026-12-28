package com.lgw.backend.lobby;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.lgw.backend.config.SecurityConfig;
import com.lgw.backend.core.CoreUnavailableException;
import com.lgw.backend.game.GameExceptionHandler;
import com.lgw.backend.game.GameExceptions.GameRejectedException;
import com.lgw.backend.game.GameExceptions.InvalidSettingException;
import com.lgw.backend.live.LiveUpdates;
import com.lgw.backend.live.VoicePresence;
import com.lgw.backend.lobby.LobbyExceptions.LobbyConflictException;
import com.lgw.backend.lobby.LobbyExceptions.LobbyNotFoundException;
import com.lgw.backend.lobby.LobbyExceptions.NotHostException;

@WebMvcTest(LobbyController.class)
@Import({SecurityConfig.class, GameExceptionHandler.class, LobbyExceptionHandler.class, VoicePresence.class})
@ActiveProfiles("test")
class LobbyControllerTest {

    private static final LobbyView WAITING = new LobbyView("l1", LobbyStatus.WAITING, "alice", "hamlet",
            Map.of("villager", 1, "werewolf", 1), false, 120, 20, true,
            List.of(new LobbyView.Member("alice", "Alice", null), new LobbyView.Member("bob", "Bob", null)),
            List.of(), null, Instant.parse("2026-12-20T12:00:00Z"));

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private LobbyService lobbies;

    @MockitoBean
    private LiveUpdates live;

    @Autowired
    private VoicePresence voice;

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD) // the voice stays known otherwise
    void theLobbyTellsWhoIsInVoice() throws Exception {
        when(lobbies.get("l1")).thenReturn(WAITING);
        voice.update(Set.of("bob", "stranger"));

        mvc.perform(get("/api/lobbies/l1").with(alice()))
                .andExpect(jsonPath("$.inVoice.length()").value(1))
                .andExpect(jsonPath("$.inVoice[0]").value("bob"));
    }

    private static RequestPostProcessor alice() {
        return oauth2Login().attributes(attrs -> {
            attrs.put("sub", "alice");
            attrs.put("id", "alice");
            attrs.put("global_name", "Alice");
        });
    }

    @Test
    void createAnswers201WithTheLobbyHostedByTheLoggedInPlayer() throws Exception {
        when(lobbies.create(argThat(user -> user.id().equals("alice") && user.displayName().equals("Alice")),
                eq(new Lobby.Settings("hamlet", null, null)))).thenReturn(WAITING);

        mvc.perform(post("/api/lobbies").with(alice()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"map":"hamlet"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/lobbies/l1"))
                .andExpect(jsonPath("$.hostId").value("alice"))
                .andExpect(jsonPath("$.roles.werewolf").value(1))
                .andExpect(jsonPath("$.phaseDurationSeconds").value(120))
                .andExpect(jsonPath("$.moveCooldownSeconds").value(20))
                .andExpect(jsonPath("$.members[1].name").value("Bob"))
                .andExpect(jsonPath("$.problems").isEmpty());
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void aHiddenCompositionIsOnlySentToTheHost() throws Exception {
        LobbyView hostedByBob = new LobbyView("l1", LobbyStatus.WAITING, "bob", "hamlet", WAITING.roles(), true,
                120, 20, false, WAITING.members(), List.of(), null, WAITING.createdAt());
        when(lobbies.get("l1")).thenReturn(hostedByBob);
        when(lobbies.list()).thenReturn(List.of(hostedByBob));
        when(live.subscribe(eq("lobby:l1"), any(), any())).thenReturn(new SseEmitter());

        mvc.perform(get("/api/lobbies/l1").with(alice()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.compositionVisible").value(false))
                .andExpect(jsonPath("$.roles").doesNotExist());
        mvc.perform(get("/api/lobbies").with(alice())).andExpect(jsonPath("$[0].roles").doesNotExist());
        mvc.perform(get("/api/lobbies/l1/events").with(alice()).accept(MediaType.TEXT_EVENT_STREAM));
        ArgumentCaptor<Supplier> snapshot = ArgumentCaptor.forClass(Supplier.class);
        verify(live).subscribe(eq("lobby:l1"), snapshot.capture(), any());
        assertThat(((Optional<LobbyView>) snapshot.getValue().get()).orElseThrow().roles()).isNull();
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void eventsStreamTheLobby() throws Exception {
        when(lobbies.get("l1")).thenReturn(WAITING);
        Runnable disconnected = () -> {
        };
        when(lobbies.connect("l1", "alice")).thenReturn(disconnected);
        when(live.subscribe(eq("lobby:l1"), any(), any(Runnable.class))).thenReturn(new SseEmitter());

        mvc.perform(get("/api/lobbies/l1/events").with(alice()).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted());

        // The stream tells that alice has the lobby open, until it closes.
        ArgumentCaptor<Supplier> snapshot = ArgumentCaptor.forClass(Supplier.class);
        verify(live).subscribe(eq("lobby:l1"), snapshot.capture(), eq(disconnected));
        assertThat(snapshot.getValue().get()).isEqualTo(Optional.of(WAITING));
        when(lobbies.get("l1")).thenThrow(new LobbyNotFoundException("l1"));
        assertThat(snapshot.getValue().get()).isEqualTo(Optional.empty()); // deleted since
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void listEventsStreamTheOpenLobbies() throws Exception {
        when(lobbies.list()).thenReturn(List.of(WAITING));
        when(live.subscribe(eq("lobbies"), any())).thenReturn(new SseEmitter());

        mvc.perform(get("/api/lobbies/events").with(alice()).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted());

        ArgumentCaptor<Supplier> snapshot = ArgumentCaptor.forClass(Supplier.class);
        verify(live).subscribe(eq("lobbies"), snapshot.capture());
        assertThat(snapshot.getValue().get()).isEqualTo(Optional.of(List.of(WAITING)));
    }

    @Test
    void listEventsRequireLogin() throws Exception {
        mvc.perform(get("/api/lobbies/events").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void eventsOfAnUnknownLobbyAnswer404() throws Exception {
        when(lobbies.get("nope")).thenThrow(new LobbyNotFoundException("nope"));

        mvc.perform(get("/api/lobbies/nope/events").with(alice()).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isNotFound());
        verify(live, never()).subscribe(any(), any());
    }

    @Test
    void eventsRequireLogin() throws Exception {
        mvc.perform(get("/api/lobbies/l1/events").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createWithoutMapAnswers400() throws Exception {
        mvc.perform(post("/api/lobbies").with(alice()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        verify(lobbies, never()).create(any(), any());
    }

    @Test
    void listAndGetAnswerTheLobbies() throws Exception {
        when(lobbies.list()).thenReturn(List.of(WAITING));
        when(lobbies.get("l1")).thenReturn(WAITING);
        when(lobbies.get("nope")).thenThrow(new LobbyNotFoundException("nope"));

        mvc.perform(get("/api/lobbies").with(alice())).andExpect(jsonPath("$[0].id").value("l1"));
        mvc.perform(get("/api/lobbies/l1").with(alice())).andExpect(jsonPath("$.status").value("WAITING"));
        mvc.perform(get("/api/lobbies/nope").with(alice()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Unknown lobby: nope"));
    }

    @Test
    void joinAndLeave() throws Exception {
        when(lobbies.join(eq("l1"), any())).thenReturn(WAITING);
        when(lobbies.leave(eq("l1"), any())).thenReturn(Optional.of(WAITING));
        when(lobbies.leave(eq("l2"), any())).thenReturn(Optional.empty());

        mvc.perform(post("/api/lobbies/l1/join").with(alice()).with(csrf())).andExpect(status().isOk());
        mvc.perform(post("/api/lobbies/l1/leave").with(alice()).with(csrf())).andExpect(status().isOk());
        mvc.perform(post("/api/lobbies/l2/leave").with(alice()).with(csrf())).andExpect(status().isNoContent());
    }

    @Test
    void theHostHandsTheLobbyOver() throws Exception {
        when(lobbies.transferHost(eq("l1"), any(), eq("bob"))).thenReturn(WAITING);
        when(lobbies.transferHost(eq("l1"), any(), eq("mallory")))
                .thenThrow(new LobbyConflictException("mallory is not in the lobby"));
        when(lobbies.transferHost(eq("l2"), any(), any())).thenThrow(new NotHostException());

        mvc.perform(post("/api/lobbies/l1/host").with(alice()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"memberId\":\"bob\"}"))
                .andExpect(status().isOk());
        verify(lobbies).transferHost(eq("l1"), argThat(user -> user.id().equals("alice")), eq("bob"));
        mvc.perform(post("/api/lobbies/l1/host").with(alice()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"memberId\":\"mallory\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("mallory is not in the lobby"));
        mvc.perform(post("/api/lobbies/l2/host").with(alice()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"memberId\":\"bob\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/lobbies/l1/host").with(alice()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void joiningAStartedLobbyAnswers409() throws Exception {
        when(lobbies.join(eq("l1"), any())).thenThrow(new LobbyConflictException("the game has already started"));

        mvc.perform(post("/api/lobbies/l1/join").with(alice()).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("the game has already started"));
    }

    @Test
    void settingsByAnotherPlayerAnswers403() throws Exception {
        when(lobbies.updateSettings(eq("l1"), any(),
                eq(new Lobby.Settings("duo", Map.of("villager", 1, "werewolf", 1), 90))))
                .thenThrow(new NotHostException());

        mvc.perform(put("/api/lobbies/l1/settings").with(alice()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"map":"duo","roles":{"villager":1,"werewolf":1},"phaseDurationSeconds":90}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("only the host can do this"));
    }

    @Test
    void aPhaseDurationThatIsNotPositiveAnswers400() throws Exception {
        mvc.perform(put("/api/lobbies/l1/settings").with(alice()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"map":"duo","phaseDurationSeconds":0}
                                """))
                .andExpect(status().isBadRequest());
        verify(lobbies, never()).updateSettings(any(), any(), any());
    }

    @Test
    void aPhaseShorterThanAMinuteAnswers400() throws Exception {
        mvc.perform(put("/api/lobbies/l1/settings").with(alice()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"map":"duo","phaseDurationSeconds":59}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("phaseDurationSeconds must be at least 60 seconds"))
                .andExpect(jsonPath("$.fields.phaseDurationSeconds").value("must be at least 60 seconds"));
        mvc.perform(post("/api/lobbies").with(alice()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"map":"duo","phaseDurationSeconds":59}
                                """))
                .andExpect(status().isBadRequest());
        verify(lobbies, never()).updateSettings(any(), any(), any());
        verify(lobbies, never()).create(any(), any());
    }

    @Test
    void theMoveCooldownIsGivenToTheLobbyAndAnswers400OutOfBounds() throws Exception {
        when(lobbies.updateSettings(eq("l1"), any(), eq(new Lobby.Settings("duo", null, 60, 30, null))))
                .thenReturn(WAITING);
        when(lobbies.updateSettings(eq("l1"), any(), eq(new Lobby.Settings("duo", null, 60, 61, null))))
                .thenThrow(new InvalidSettingException("moveCooldownSeconds", "must be at most 60 seconds"));

        mvc.perform(put("/api/lobbies/l1/settings").with(alice()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"map":"duo","phaseDurationSeconds":60,"moveCooldownSeconds":30}
                                """))
                .andExpect(status().isOk());
        mvc.perform(put("/api/lobbies/l1/settings").with(alice()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"map":"duo","phaseDurationSeconds":60,"moveCooldownSeconds":61}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("moveCooldownSeconds must be at most 60 seconds"))
                .andExpect(jsonPath("$.fields.moveCooldownSeconds").value("must be at most 60 seconds"));
    }

    @Test
    void startAnswersTheStartedLobbyOrTheCoreErrors() throws Exception {
        LobbyView started = new LobbyView("l1", LobbyStatus.STARTED, "alice", "hamlet", WAITING.roles(), false,
                120, 20, true, WAITING.members(), List.of(), "g1", WAITING.createdAt());
        when(lobbies.start(eq("l1"), any())).thenReturn(started);
        when(lobbies.start(eq("l2"), any())).thenThrow(new GameRejectedException("no spawn points"));
        when(lobbies.start(eq("l3"), any())).thenThrow(new CoreUnavailableException("Cannot reach the core"));

        mvc.perform(post("/api/lobbies/l1/start").with(alice()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameId").value("g1"));
        mvc.perform(post("/api/lobbies/l2/start").with(alice()).with(csrf()))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(post("/api/lobbies/l3/start").with(alice()).with(csrf()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void lobbiesRequireLoginAndTheCsrfToken() throws Exception {
        mvc.perform(get("/api/lobbies")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/lobbies/l1/join").with(alice())).andExpect(status().isForbidden());
        verify(lobbies, never()).join(any(), any());
    }
}
