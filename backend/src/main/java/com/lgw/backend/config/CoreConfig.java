package com.lgw.backend.config;

import com.lgw.backend.core.CoreEventDispatcher;
import com.lgw.backend.core.CoreProperties;
import com.lgw.backend.core.CoreSocketClient;
import com.lgw.backend.core.protocol.CoreProtocol;
import com.lgw.backend.deploy.VersionedIds;
import com.lgw.backend.game.GameService;
import com.lgw.backend.lobby.CompositionProperties;
import com.lgw.backend.lobby.LobbyService;
import com.lgw.backend.map.MapService;
import com.lgw.backend.role.RoleService;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import tools.jackson.databind.json.JsonMapper;

/** Connection to the core, and the map, role, game and lobby services on top of it. */
@Configuration(proxyBeanMethods = false)
public class CoreConfig {

    @Bean(destroyMethod = "close")
    CoreSocketClient coreSocketClient(CoreProperties properties, JsonMapper jsonMapper) {
        return new CoreSocketClient(properties, jsonMapper);
    }

    @Bean
    RoleService roleService(CoreSocketClient client, CoreProperties properties) {
        return new RoleService(client::send, properties.responseTimeout());
    }

    @Bean
    MapService mapService(CoreSocketClient client, CoreProperties properties) {
        return new MapService(client::send, properties.responseTimeout());
    }

    @Bean
    GameService gameService(CoreSocketClient client, MapService maps, RoleService roles, CoreProperties properties,
                            JsonMapper jsonMapper, @Value("${lgw.version:}") String version,
                            @Value("${lgw.game.retention:6h}") Duration retention) {
        GameService games = new GameService(client::send, maps, roles, properties.responseTimeout(),
                VersionedIds.generator(version), retention);
        client.addListener(new CoreEventDispatcher(new CoreProtocol(jsonMapper), List.of(maps, roles, games)));
        return games;
    }

    @Bean
    LobbyService lobbyService(GameService games, MapService maps, RoleService roles, CompositionProperties composition,
                              @Value("${lgw.game.phase-duration-seconds:120}") int phaseDurationSeconds,
                              @Value("${lgw.game.move-cooldown-seconds:20}") int moveCooldownSeconds,
                              @Value("${lgw.lobby.absence-grace:20s}") Duration absenceGrace,
                              @Value("${lgw.version:}") String version) {
        return new LobbyService(games, maps, roles, phaseDurationSeconds, moveCooldownSeconds, absenceGrace,
                VersionedIds.generator(version), composition);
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
