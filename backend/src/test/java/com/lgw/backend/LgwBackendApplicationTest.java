package com.lgw.backend;

import static org.assertj.core.api.Assertions.assertThat;

import com.lgw.backend.core.CoreProperties;
import com.lgw.backend.core.CoreSocketClient;
import com.lgw.backend.lobby.CompositionProperties;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** The application starts even when the core is not reachable. */
@SpringBootTest(args = "--lgw.core.port=9123")
@ActiveProfiles("test")
class LgwBackendApplicationTest {

    @Autowired
    private CoreProperties coreProperties;

    @Autowired
    private CoreSocketClient coreSocketClient;

    @Autowired
    private CompositionProperties composition;

    /** The packaged composition.yml: the underscores of the names are kept, and every role of the core has a weight. */
    @Test
    void theWeightsOfTheRolesAreRead() {
        assertThat(composition.weights()).containsOnlyKeys("villager", "idiot", "little_girl", "cupid", "bear_tamer", "bodyguard",
                "hunter", "witch", "chatty_seer", "seer", "werewolf", "trickster_werewolf", "warwick", "infect_father",
                "assassin", "kira", "white_werewolf");
        assertThat(composition.weights()).containsEntry("chatty_seer", BigDecimal.valueOf(5))
                .containsEntry("werewolf", BigDecimal.valueOf(-6));
    }

    @Test
    void contextLoadsWithoutCore() {
        assertThat(coreSocketClient).isNotNull();
        assertThat(coreProperties.host()).isEqualTo("localhost");
        assertThat(coreProperties.port()).isEqualTo(9123);
    }
}
