package com.lgw.core.game;

import com.lgw.core.config.GameConfiguration;
import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.SpawnAssigner;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestMaps;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GameFactoryTest {

    private static final MapCatalog MAPS = TestMaps.bundled();
    private static final List<PlayerId> PLAYERS =
            IntStream.rangeClosed(1, 5).mapToObj(i -> PlayerId.of("p" + i)).toList();

    private final GameFactory factory = new GameFactory(new TeamAssigner(new Random(1)),
            new SpawnAssigner(new Random(1)), MAPS, new MutableClock());

    private static GameConfiguration configuration(String map) {
        return new GameConfiguration(GameId.of("g1"), map, PLAYERS, Map.of(Team.VILLAGER, 3, Team.WEREWOLF, 2));
    }

    @Test
    void createsAGameOnTheChosenMap() {
        Game game = factory.create(configuration("village"));

        assertEquals(GameId.of("g1"), game.id());
        assertEquals("village", game.map().name());
        assertFalse(game.isOver());
        GameStart start = game.start();
        assertEquals(PLAYERS, List.copyOf(start.assignments().keySet()));
        assertEquals(PLAYERS, List.copyOf(start.positions().keySet()));
        List<String> places = start.positions().values().stream().sorted().toList();
        List<String> expected = MAPS.find("village").orElseThrow().spawnsFor(5).orElseThrow().stream().sorted().toList();
        assertEquals(expected, places);
    }

    @Test
    void refusesAnUnknownMap() {
        assertThrows(IllegalArgumentException.class, () -> factory.create(configuration("atlantis")));
    }

    @Test
    void refusesAPlayerCountTheMapDoesNotSupport() {
        assertThrows(IllegalArgumentException.class, () -> factory.create(configuration("hamlet")));
    }

    @Test
    void validatesItsDependencies() {
        TeamAssigner teams = new TeamAssigner(new Random());
        SpawnAssigner spawns = new SpawnAssigner(new Random());
        MutableClock clock = new MutableClock();
        assertThrows(NullPointerException.class, () -> new GameFactory(null, spawns, MAPS, clock));
        assertThrows(NullPointerException.class, () -> new GameFactory(teams, null, MAPS, clock));
        assertThrows(NullPointerException.class, () -> new GameFactory(teams, spawns, null, clock));
        assertThrows(NullPointerException.class, () -> new GameFactory(teams, spawns, MAPS, null));
    }
}
