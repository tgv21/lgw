package com.lgw.backend.lobby;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lgw.backend.config.SecurityConfig;
import com.lgw.backend.game.GameExceptionHandler;
import com.lgw.backend.game.GameExceptions.GameNotFoundException;
import com.lgw.backend.game.GameExceptions.NotAllowedException;
import com.lgw.backend.live.VoicePresence;
import com.lgw.backend.lobby.LobbyExceptions.LobbyConflictException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(RematchController.class)
@Import({SecurityConfig.class, GameExceptionHandler.class, LobbyExceptionHandler.class, VoicePresence.class})
@ActiveProfiles("test")
class RematchControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private LobbyService lobbies;

    private static RequestPostProcessor alice() {
        return oauth2Login().attributes(attrs -> {
            attrs.put("sub", "alice");
            attrs.put("id", "alice");
            attrs.put("global_name", "Alice");
        });
    }

    @Test
    void answersTheLobbyAsThePlayerSeesIt() throws Exception {
        // Hosted by Bob with a hidden composition: Alice does not get the roles.
        when(lobbies.rematch(eq("g1"), argThat(user -> user.id().equals("alice")))).thenReturn(new LobbyView("l2",
                LobbyStatus.WAITING, "bob", "hamlet", Map.of("villager", 1, "werewolf", 1), true, 120, 20, false,
                List.of(new LobbyView.Member("bob", "Bob", null), new LobbyView.Member("alice", "Alice", null)),
                List.of(), null, Instant.parse("2026-12-20T12:00:00Z")));

        mvc.perform(post("/api/games/g1/rematch").with(alice()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("l2"))
                .andExpect(jsonPath("$.roles").doesNotExist());
    }

    @Test
    void theRefusalsAreProblems() throws Exception {
        when(lobbies.rematch(any(), any()))
                .thenThrow(new GameNotFoundException("g1"))
                .thenThrow(new NotAllowedException("you are not a player of this game"))
                .thenThrow(new LobbyConflictException("the game is not over"));

        mvc.perform(post("/api/games/g1/rematch").with(alice()).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post("/api/games/g1/rematch").with(alice()).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post("/api/games/g1/rematch").with(alice()).with(csrf())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("the game is not over"));
        mvc.perform(post("/api/games/g1/rematch").with(csrf())).andExpect(status().isUnauthorized());
    }
}
