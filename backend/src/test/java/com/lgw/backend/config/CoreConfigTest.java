package com.lgw.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.lgw.backend.core.CoreProperties;
import com.lgw.backend.core.CoreSocketClient;
import com.lgw.backend.lobby.CompositionProperties;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** The core client is closed when the application stops. */
class CoreConfigTest {

    @EnableConfigurationProperties({CoreProperties.class, CompositionProperties.class})
    static class TestConfig {
    }

    @Test
    void clientIsClosedOnShutdown() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CountDownLatch endOfStream = new CountDownLatch(1);
            Thread.ofVirtual().start(() -> {
                try (Socket s = server.accept()) {
                    if (s.getInputStream().read() == -1) {
                        endOfStream.countDown();
                    }
                } catch (IOException ignored) {
                    // test finished
                }
            });

            CoreSocketClient[] client = new CoreSocketClient[1];
            new ApplicationContextRunner()
                    // As in the application: "20s" → Duration for @Value.
                    .withInitializer(context -> context.getBeanFactory()
                            .setConversionService(ApplicationConversionService.getSharedInstance()))
                    .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
                    .withUserConfiguration(TestConfig.class, CoreConfig.class)
                    .withPropertyValues("lgw.core.port=" + server.getLocalPort())
                    .run(context -> {
                        client[0] = context.getBean(CoreSocketClient.class);
                        client[0].connect();
                        assertThat(client[0].isConnected()).isTrue();
                    });

            assertThat(client[0].isConnected()).isFalse();
            assertThat(endOfStream.await(1, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void defaultTimeoutsAreApplied() {
        new ApplicationContextRunner()
                .withUserConfiguration(TestConfig.class)
                .withPropertyValues("lgw.core.port=9000")
                .run(context -> {
                    CoreProperties properties = context.getBean(CoreProperties.class);
                    assertThat(properties.connectTimeout()).isEqualTo(Duration.ofSeconds(5));
                    assertThat(properties.responseTimeout()).isEqualTo(Duration.ofSeconds(10));
                    assertThat(properties.reconnect().initialDelay()).isEqualTo(Duration.ofSeconds(1));
                    assertThat(properties.reconnect().maxDelay()).isEqualTo(Duration.ofSeconds(30));
                });
    }

    @Test
    void reconnectDelaysCanBeConfigured() {
        new ApplicationContextRunner()
                .withUserConfiguration(TestConfig.class)
                .withPropertyValues("lgw.core.port=9000",
                        "lgw.core.reconnect.initial-delay=200ms",
                        "lgw.core.reconnect.max-delay=5s")
                .run(context -> {
                    CoreProperties properties = context.getBean(CoreProperties.class);
                    assertThat(properties.reconnect().initialDelay()).isEqualTo(Duration.ofMillis(200));
                    assertThat(properties.reconnect().maxDelay()).isEqualTo(Duration.ofSeconds(5));
                });
    }
}
