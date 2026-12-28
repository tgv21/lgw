package com.lgw.backend.history;

import com.lgw.backend.game.FinishedGame;
import com.lgw.backend.lobby.CompositionProperties;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps the games that ended in PostgreSQL ({@code db/history-schema-postgresql.sql}), to measure how often each team
 * and each role wins and adjust {@code composition.yml}.
 *
 * <p>Written in the background: a slow or missing database never holds the games back. A game that cannot be written is
 * logged whole.
 */
public class GameHistory implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(GameHistory.class);

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final CompositionProperties composition;
    private final ExecutorService writer =
            Executors.newSingleThreadExecutor(Thread.ofPlatform().name("game-history").factory());

    public GameHistory(DataSource dataSource, CompositionProperties composition) {
        this.jdbc = JdbcClient.create(dataSource);
        this.transaction = new TransactionTemplate(new JdbcTransactionManager(dataSource));
        this.composition = composition;
    }

    /** Writes the game later, in the background: returns at once. */
    public void record(FinishedGame game) {
        writer.execute(() -> {
            try {
                write(game);
                log.info("Game {} kept in the history", game.id());
            } catch (RuntimeException e) {
                log.error("Game {} could not be kept in the history: {}", game.id(), game, e);
            }
        });
    }

    /** Writes the game and its players, all or nothing; a game already written is left as it is. */
    void write(FinishedGame game) {
        transaction.executeWithoutResult(_ -> {
            int written = jdbc.sql("""
                            INSERT INTO finished_game (id, map, player_count, started_at, ended_at, days, last_phase,
                                phase_seconds, cooldown_seconds, random_couple, balance, winning_team)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING""")
                    .params(Arrays.asList(game.id(), game.map(), game.players().size(),
                            Timestamp.from(game.startedAt()), Timestamp.from(game.endedAt()), game.days(),
                            game.lastPhase().name(), game.phaseSeconds(), game.cooldownSeconds(), game.randomCouple(),
                            balance(game.players()), game.winningTeam()))
                    .update();
            if (written == 0) {
                return;
            }
            int number = 0;
            for (FinishedGame.Player player : game.players()) {
                jdbc.sql("""
                                INSERT INTO finished_game_player (game_id, player_number, role, start_team, final_team,
                                    survived, won, death_cause)
                                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""")
                        .params(Arrays.asList(game.id(), ++number, player.role(), player.startTeam(),
                                player.finalTeam(), player.survived(), player.won(), player.deathCause()))
                        .update();
            }
        });
    }

    /** The sum of the weights of the roles, with those of today; {@code null} if one has no weight. */
    BigDecimal balance(List<FinishedGame.Player> players) {
        BigDecimal sum = BigDecimal.ZERO;
        for (FinishedGame.Player player : players) {
            BigDecimal weight = player.role() == null ? null : composition.weights().get(player.role());
            if (weight == null) {
                return null;
            }
            sum = sum.add(weight);
        }
        return sum;
    }

    /** Waits for the games being written. */
    @Override
    public void close() {
        writer.close();
    }
}
