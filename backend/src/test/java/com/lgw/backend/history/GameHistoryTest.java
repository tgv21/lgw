package com.lgw.backend.history;

import static org.assertj.core.api.Assertions.assertThat;

import com.lgw.backend.game.FinishedGame;
import com.lgw.backend.game.Phase;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The history written in a real PostgreSQL, with the tables the backend creates when it starts.
 *
 * <p>Skipped unless a database is given (user {@code lgw}, password {@code change-me}); use an empty one:
 * <pre>
 * docker run -d --rm --name lgw-test-db -p 127.0.0.1:55432:5432 -e POSTGRES_USER=lgw -e POSTGRES_PASSWORD=change-me postgres:16-alpine
 * mvn -f backend/pom.xml test "-Dlgw.test.db=jdbc:postgresql://localhost:55432/lgw"
 * </pre>
 */
@EnabledIfSystemProperty(named = "lgw.test.db", matches = ".+")
@SpringBootTest
@ActiveProfiles({"test", "postgres"})
class GameHistoryTest {

    @Autowired
    private GameHistory history;

    @Autowired
    private DataSource dataSource;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getProperty("lgw.test.db"));
        registry.add("spring.datasource.username", () -> "lgw");
        registry.add("spring.datasource.password", () -> "change-me");
    }

    private static FinishedGame game(String winningTeam, String... roles) {
        List<FinishedGame.Player> players = Arrays.stream(roles)
                .map(role -> new FinishedGame.Player(role, "VILLAGER", "WEREWOLF", false, true, "VOTE")).toList();
        return new FinishedGame(UUID.randomUUID().toString(), "village", Instant.parse("2026-12-28T20:00:00Z"),
                Instant.parse("2026-12-28T20:30:00Z"), 3, Phase.NIGHT, 120L, 20, false, winningTeam, players);
    }

    @Test
    void aGameIsWrittenOnceWithItsPlayers() {
        FinishedGame game = game("WEREWOLF", "seer", "villager");

        history.write(game);
        history.write(game);

        JdbcClient jdbc = JdbcClient.create(dataSource);
        Map<String, Object> row = jdbc.sql("SELECT * FROM finished_game WHERE id = ?").param(game.id()).query().singleRow();
        assertThat(row).containsEntry("map", "village").containsEntry("player_count", 2).containsEntry("days", 3)
                .containsEntry("last_phase", "NIGHT").containsEntry("winning_team", "WEREWOLF");
        assertThat((BigDecimal) row.get("balance")).isEqualByComparingTo(history.balance(game.players()));
        assertThat(jdbc.sql("SELECT role, final_team, death_cause FROM finished_game_player WHERE game_id = ? "
                + "ORDER BY player_number").param(game.id()).query().listOfRows()).containsExactly(
                Map.of("role", "seer", "final_team", "WEREWOLF", "death_cause", "VOTE"),
                Map.of("role", "villager", "final_team", "WEREWOLF", "death_cause", "VOTE"));
    }

    @Test
    void aGameNobodyWonWithARoleWithoutWeightIsWritten() {
        FinishedGame game = game(null, "unknown");

        history.write(game);

        Map<String, Object> row = JdbcClient.create(dataSource).sql("SELECT * FROM finished_game WHERE id = ?")
                .param(game.id()).query().singleRow();
        assertThat(row.get("winning_team")).isNull();
        assertThat(row.get("balance")).isNull();
    }
}
