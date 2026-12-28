package com.lgw.backend.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.lgw.backend.game.GameService;
import com.lgw.backend.live.VoicePresence;
import com.lgw.backend.lobby.LobbyService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/** The voice is off unless a bot is configured. */
class VoiceConfigTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(VoiceProperties.class)
    static class Properties {
    }

    // The runner does not publish ApplicationReadyEvent: nothing connects to Discord.
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Properties.class, VoiceConfig.class)
            .withBean(GameService.class, () -> mock(GameService.class))
            .withBean(VoicePresence.class)
            .withBean(LobbyService.class, () -> mock(LobbyService.class));

    @Test
    void offUnlessEverythingIsSet() {
        runner.withPropertyValues("lgw.voice.bot-token=", "lgw.voice.guild-id=1", "lgw.voice.category-id=2")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(VoiceRooms.class));
        runner.withPropertyValues("lgw.voice.bot-token=secret", "lgw.voice.guild-id=1")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(VoiceRooms.class));
    }

    @Test
    void onWhenEverythingIsSet() {
        runner.withPropertyValues("lgw.voice.bot-token=secret", "lgw.voice.guild-id=1",
                "lgw.voice.category-id=2").run(context -> {
            assertThat(context).hasSingleBean(VoiceRooms.class);
            assertThat(context.getBean(VoiceProperties.class).toString()).doesNotContain("secret");
        });
    }
}
