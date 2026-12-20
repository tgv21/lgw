package com.lgw.backend.config;

import com.lgw.backend.core.CoreEventDispatcher;
import com.lgw.backend.core.CoreProperties;
import com.lgw.backend.core.CoreSocketClient;
import com.lgw.backend.core.protocol.CoreProtocol;
import com.lgw.backend.game.GameService;
import com.lgw.backend.lobby.LobbyService;
import com.lgw.backend.map.MapService;
import java.util.List;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import tools.jackson.databind.json.JsonMapper;

/** Connection to the core, and the map, game and lobby services on top of it. */
@Configuration(proxyBeanMethods = false)
public class CoreConfig {

    @Bean(destroyMethod = "close")
    CoreSocketClient coreSocketClient(CoreProperties properties, JsonMapper jsonMapper) {
        return new CoreSocketClient(properties, jsonMapper);
    }

    @Bean
    MapService mapService(CoreSocketClient client, CoreProperties properties) {
        return new MapService(client::send, properties.responseTimeout());
    }

    @Bean
    GameService gameService(CoreSocketClient client, MapService maps, CoreProperties properties,
                            JsonMapper jsonMapper) {
        GameService games = new GameService(client::send, maps, properties.responseTimeout());
        client.addListener(new CoreEventDispatcher(new CoreProtocol(jsonMapper), List.of(maps, games)));
        return games;
    }

    @Bean
    LobbyService lobbyService(GameService games, MapService maps) {
        return new LobbyService(games, maps);
    }

    /**
     * Connects to the core once the application is up. If the core is not reachable yet, or when the
     * connection is lost later, the client keeps retrying in the background. Each connection reloads the maps.
     */
    @EventListener(ApplicationReadyEvent.class)
    void connectToCore(ApplicationReadyEvent event) {
        event.getApplicationContext().getBean(CoreSocketClient.class).start();
    }
}
