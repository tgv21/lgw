package com.lgw.backend;

import static org.assertj.core.api.Assertions.assertThat;

import com.lgw.backend.core.CoreProperties;
import com.lgw.backend.core.CoreSocketClient;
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

    @Test
    void contextLoadsWithoutCore() {
        assertThat(coreSocketClient).isNotNull();
        assertThat(coreProperties.host()).isEqualTo("localhost");
        assertThat(coreProperties.port()).isEqualTo(9123);
    }
}
