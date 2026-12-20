package com.lgw.backend.config;

import com.lgw.backend.core.CoreEventDispatcher;
import com.lgw.backend.core.CoreProperties;
import com.lgw.backend.core.CoreSocketClient;
import com.lgw.backend.core.protocol.CoreProtocol;
import com.lgw.backend.game.GameService;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import tools.jackson.databind.json.JsonMapper;

/** Connection to the core and the game service on top of it. */
@Configuration(proxyBeanMethods = false)
public class CoreConfig {

    @Bean(destroyMethod = "close")
    CoreSocketClient coreSocketClient(CoreProperties properties, JsonMapper jsonMapper) {
        return new CoreSocketClient(properties, jsonMapper);
    }

    @Bean
    GameService gameService(CoreSocketClient client, CoreProperties properties, JsonMapper jsonMapper) {
        GameService service = new GameService(client::send, properties.responseTimeout());
        client.addListener(new CoreEventDispatcher(new CoreProtocol(jsonMapper), service));
        return service;
    }

    /**
     * Connects to the core once the application is up. If the core is not reachable yet, or when the
     * connection is lost later, the client keeps retrying in the background.
     */
    @EventListener(ApplicationReadyEvent.class)
    void connectToCore(ApplicationReadyEvent event) {
        event.getApplicationContext().getBean(CoreSocketClient.class).start();
    }
}
