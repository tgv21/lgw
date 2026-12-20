package com.lgw.backend.map;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lgw.backend.config.SecurityConfig;
import com.lgw.backend.core.CoreUnavailableException;
import com.lgw.backend.game.GameExceptionHandler;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MapController.class)
@Import({SecurityConfig.class, GameExceptionHandler.class})
@ActiveProfiles("test")
class MapControllerTest {

    private static final GameMap HAMLET = new GameMap("hamlet", "A few houses around a well", List.of(2, 3),
            List.of(new GameMap.Node("well", 4), new GameMap.Node("barn", 2)),
            List.of(List.of("well", "barn")),
            Map.of(2, List.of("well", "barn"), 3, List.of("well", "well", "barn")));

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private MapService maps;

    @Test
    void listAnswersEveryMap() throws Exception {
        when(maps.listMaps()).thenReturn(List.of(HAMLET.summary()));

        mvc.perform(get("/api/maps").with(oauth2Login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("hamlet"))
                .andExpect(jsonPath("$[0].description").value("A few houses around a well"))
                .andExpect(jsonPath("$[0].playerCounts[1]").value(3))
                .andExpect(jsonPath("$[0].nodes").doesNotExist());
    }

    @Test
    void getAnswersTheWholeMap() throws Exception {
        when(maps.getMap("hamlet")).thenReturn(HAMLET);

        mvc.perform(get("/api/maps/hamlet").with(oauth2Login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("hamlet"))
                .andExpect(jsonPath("$.playerCounts.length()").value(2))
                .andExpect(jsonPath("$.nodes[0].name").value("well"))
                .andExpect(jsonPath("$.nodes[0].capacity").value(4))
                .andExpect(jsonPath("$.edges[0][0]").value("well"))
                .andExpect(jsonPath("$.edges[0][1]").value("barn"))
                .andExpect(jsonPath("$.spawns['3'].length()").value(3));
    }

    @Test
    void unknownMapAnswers404() throws Exception {
        when(maps.getMap("atlantis")).thenThrow(new MapNotFoundException("atlantis"));

        mvc.perform(get("/api/maps/atlantis").with(oauth2Login()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Unknown map: atlantis"));
    }

    @Test
    void mapsNeverLoadedAndCoreDownAnswers503() throws Exception {
        when(maps.listMaps()).thenThrow(new CoreUnavailableException("Cannot reach the core"));

        mvc.perform(get("/api/maps").with(oauth2Login()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void mapsRequireLogin() throws Exception {
        mvc.perform(get("/api/maps")).andExpect(status().isUnauthorized());
    }
}
