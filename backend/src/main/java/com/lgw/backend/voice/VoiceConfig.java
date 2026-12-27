package com.lgw.backend.voice;

import com.lgw.backend.game.GameService;
import com.lgw.backend.live.VoicePresence;
import com.lgw.backend.lobby.LobbyService;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

/** Proximity voice on Discord, when a bot is configured (see {@link VoiceProperties}). */
@Configuration(proxyBeanMethods = false)
@Conditional(VoiceConfig.BotConfigured.class)
public class VoiceConfig {

    static class BotConfigured implements Condition {

        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            Environment environment = context.getEnvironment();
            return StringUtils.hasText(environment.getProperty("lgw.voice.bot-token"))
                    && StringUtils.hasText(environment.getProperty("lgw.voice.guild-id"))
                    && StringUtils.hasText(environment.getProperty("lgw.voice.category-id"));
        }
    }

    @Bean(destroyMethod = "close")
    VoiceRooms voiceRooms(VoiceProperties properties, GameService games, LobbyService lobbies,
                          VoicePresence presence) {
        VoiceRooms rooms = new VoiceRooms(new JdaVoiceServer(properties),
                () -> VoicePlan.of(lobbies.gathering(), games.voiceGroups()), presence::update);
        games.addChangeListener(gameId -> rooms.refresh());
        lobbies.addChangeListener(lobbyId -> rooms.refresh());
        return rooms;
    }

    @EventListener(ApplicationReadyEvent.class)
    void connectToDiscord(ApplicationReadyEvent event) {
        event.getApplicationContext().getBean(VoiceRooms.class).start();
    }
}
