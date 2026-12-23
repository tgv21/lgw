package com.lgw.backend.deploy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** {@code GET /actuator/activity} answers without login: the deployment script reads it to stop old versions. */
@SpringBootTest(args = "--lgw.core.port=9123", properties = "lgw.version=v7")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ActivityEndpointTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void anEmptyBackendIsIdle() throws Exception {
        mvc.perform(get("/actuator/activity"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value("v7"))
                .andExpect(jsonPath("$.lobbies").value(0))
                .andExpect(jsonPath("$.games").value(0))
                .andExpect(jsonPath("$.idle").value(true));
    }
}
