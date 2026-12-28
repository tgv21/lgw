package com.lgw.core.testsupport;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Game;
import com.lgw.core.game.GameSetup;
import com.lgw.core.role.Role;

import java.time.Duration;
import java.time.InstantSource;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.random.RandomGenerator;

/**
 * Builds games for tests, on the {@link TestMaps#line()} map.
 */
public final class TestGames {

    /** Phase duration of the test games. */
    public static final Duration PHASE = Duration.ofSeconds(60);

    private TestGames() {
    }

    /**
     * Every player starts on place {@code a}.
     */
    public static Game game(GameId id, Map<PlayerId, Role> roles, InstantSource clock) {
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        roles.keySet().forEach(player -> positions.put(player, "a"));
        return game(id, roles, positions, clock);
    }

    public static Game game(GameId id, Map<PlayerId, Role> roles, Map<PlayerId, String> positions,
                            InstantSource clock) {
        return game(id, roles, positions, clock, new Random(0));
    }

    /**
     * @param random draws the victim of the werewolves on a tie
     */
    public static Game game(GameId id, Map<PlayerId, Role> roles, Map<PlayerId, String> positions,
                            InstantSource clock, RandomGenerator random) {
        return new Game(new GameSetup(id, roles, TestMaps.line(), positions, PHASE), clock, random);
    }

    /**
     * @param moveCooldown minimum delay between two moves of a player
     */
    public static Game game(GameId id, Map<PlayerId, Role> roles, Map<PlayerId, String> positions,
                            InstantSource clock, Duration moveCooldown) {
        return new Game(new GameSetup(id, roles, TestMaps.line(), positions, PHASE, moveCooldown), clock,
                new Random(0));
    }
}
