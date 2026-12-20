package com.lgw.backend.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lgw.backend.config.DevSecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** The dev login of the {@code dev} profile: the player is named by a header. */
@WebMvcTest(MeController.class)
@Import(DevSecurityConfig.class)
@ActiveProfiles({"test", "dev"})
class DevLoginTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void theDevUserHeaderLogsThePlayerIn() throws Exception {
        mvc.perform(get("/api/me")
                        .header(CurrentUserArgumentResolver.DEV_USER_HEADER, "alice")
                        .header(CurrentUserArgumentResolver.DEV_NAME_HEADER, "Alice%20la%20Louve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("alice"))
                .andExpect(jsonPath("$.displayName").value("Alice la Louve"));
    }

    @Test
    void withoutNameTheIdIsShown() throws Exception {
        mvc.perform(get("/api/me").header(CurrentUserArgumentResolver.DEV_USER_HEADER, "bob"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("bob"));
    }

    @Test
    void missingOrInvalidIdAnswers401() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").header(CurrentUserArgumentResolver.DEV_USER_HEADER, "not valid!"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authOptionsOfferTheDevLogin() throws Exception {
        mvc.perform(get("/api/auth/options"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.discord").value(false))
                .andExpect(jsonPath("$.devLogin").value(true));
    }
}
