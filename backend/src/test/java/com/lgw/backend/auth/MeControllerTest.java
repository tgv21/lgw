package com.lgw.backend.auth;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lgw.backend.config.SecurityConfig;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MeController.class)
@Import(SecurityConfig.class)
@ActiveProfiles("test")
class MeControllerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void meReturnsDiscordAccountWhenLoggedIn() throws Exception {
        mvc.perform(get("/api/me").with(oauth2Login().attributes(attrs -> attrs.putAll(Map.of(
                        "id", "42",
                        "username", "loup",
                        "global_name", "Le Loup")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("42"))
                .andExpect(jsonPath("$.username").value("loup"))
                .andExpect(jsonPath("$.displayName").value("Le Loup"));
    }

    @Test
    void apiAnswers401WhenNotLoggedIn() throws Exception {
        mvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void nonApiPagesRedirectToDiscordLogin() throws Exception {
        mvc.perform(get("/").accept(org.springframework.http.MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location",
                        org.hamcrest.Matchers.endsWith("/oauth2/authorization/discord")));
    }

    @Test
    void loginEndpointRedirectsToDiscord() throws Exception {
        mvc.perform(get("/oauth2/authorization/discord"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location",
                        org.hamcrest.Matchers.startsWith("https://discord.com/oauth2/authorize?")))
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("client_id=test-client-id")))
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("scope=identify%20email")));
    }

    @Test
    void logoutAnswers204() throws Exception {
        mvc.perform(post("/api/logout").with(oauth2Login()).with(csrf()))
                .andExpect(status().isNoContent());
    }

    @Test
    void logoutWithoutCsrfIsRejected() throws Exception {
        mvc.perform(post("/api/logout").with(oauth2Login()))
                .andExpect(status().isForbidden());
    }
}
