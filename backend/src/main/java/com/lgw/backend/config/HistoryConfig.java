package com.lgw.backend.config;

import com.lgw.backend.game.GameService;
import com.lgw.backend.history.GameHistory;
import com.lgw.backend.lobby.CompositionProperties;
import javax.sql.DataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** The history of the games: only with a database, so with the {@code postgres} profile. */
@Configuration(proxyBeanMethods = false)
@Profile("postgres")
public class HistoryConfig {

    @Bean(destroyMethod = "close")
    GameHistory gameHistory(DataSource dataSource, CompositionProperties composition, GameService games) {
        GameHistory history = new GameHistory(dataSource, composition);
        games.addEndListener(history::record);
        return history;
    }
}
