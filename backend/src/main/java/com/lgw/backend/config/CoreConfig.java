package com.lgw.backend.config;

import com.lgw.backend.core.CoreProperties;
import com.lgw.backend.core.CoreSocketClient;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
public class CoreConfig {

    @Bean(destroyMethod = "close")
    CoreSocketClient coreSocketClient(CoreProperties properties, JsonMapper jsonMapper) {
        return new CoreSocketClient(properties, jsonMapper);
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
