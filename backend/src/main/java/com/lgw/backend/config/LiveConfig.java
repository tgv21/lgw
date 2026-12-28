package com.lgw.backend.config;

import com.lgw.backend.game.GameService;
import com.lgw.backend.live.LiveUpdates;
import com.lgw.backend.live.VoicePresence;
import com.lgw.backend.lobby.LobbyService;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Server-Sent Events: every change of a game or a lobby is pushed to the browsers that follow it, and to those
 * that follow the list of lobbies.
 */
@Configuration(proxyBeanMethods = false)
public class LiveConfig {

    @Bean
    VoicePresence voicePresence() {
        return new VoicePresence();
    }

    @Bean(destroyMethod = "close")
    LiveUpdates liveUpdates(GameService games, LobbyService lobbies, VoicePresence voice,
                            @Value("${lgw.live.timeout:30m}") Duration timeout,
                            @Value("${lgw.live.heartbeat:20s}") Duration heartbeat) {
        LiveUpdates live = new LiveUpdates(timeout, heartbeat);
        games.addChangeListener(gameId -> live.publish(LiveUpdates.gameTopic(gameId)));
        lobbies.addChangeListener(lobbyId -> {
            live.publish(LiveUpdates.lobbyTopic(lobbyId));
            live.publish(LiveUpdates.LOBBIES_TOPIC);
        });
        voice.addChangeListener(live::publishLobbiesAndGames);
        return live;
    }
}
