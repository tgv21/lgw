package com.lgw.core.testsupport;

import com.lgw.core.config.ConfigurationValidator;
import com.lgw.core.game.GameFactory;
import com.lgw.core.game.RoleAssigner;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.SpawnAssigner;
import com.lgw.core.role.RoleCatalog;
import com.lgw.core.session.GameListener;
import com.lgw.core.session.GameManager;
import com.lgw.core.session.PhaseScheduler;

import java.time.InstantSource;
import java.util.Random;

/**
 * Wires a real game engine for tests, with the standard roles.
 */
public final class TestEngine {

    private TestEngine() {
    }

    /**
     * With a {@link ManualPhaseScheduler} that never fires on its own.
     */
    public static GameManager gameManager(MapCatalog maps, long seed, InstantSource clock, GameListener listener) {
        return gameManager(maps, seed, clock, listener, new ManualPhaseScheduler());
    }

    public static GameManager gameManager(MapCatalog maps, long seed, InstantSource clock, GameListener listener,
                                          PhaseScheduler scheduler) {
        Random random = new Random(seed);
        RoleCatalog roles = RoleCatalog.standard();
        GameFactory factory = new GameFactory(new RoleAssigner(random), new SpawnAssigner(random), maps, roles, clock,
                random);
        return new GameManager(new ConfigurationValidator(maps, roles), factory, listener, scheduler);
    }
}
