package com.lgw.core.testsupport;

import com.lgw.core.config.ConfigurationValidator;
import com.lgw.core.game.GameFactory;
import com.lgw.core.game.TeamAssigner;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.SpawnAssigner;
import com.lgw.core.session.GameListener;
import com.lgw.core.session.GameManager;

import java.time.InstantSource;
import java.util.Random;

/**
 * Wires a real game engine for tests.
 */
public final class TestEngine {

    private TestEngine() {
    }

    public static GameManager gameManager(MapCatalog maps, long seed, InstantSource clock, GameListener listener) {
        Random random = new Random(seed);
        GameFactory factory = new GameFactory(new TeamAssigner(random), new SpawnAssigner(random), maps, clock);
        return new GameManager(new ConfigurationValidator(maps), factory, listener);
    }
}
