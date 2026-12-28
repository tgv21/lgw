package com.lgw.core.game;

import com.lgw.core.config.GameConfiguration;
import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.SpawnAssigner;
import com.lgw.core.role.RoleCatalog;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestMaps;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GameFactoryTest {

    private static final MapCatalog MAPS = TestMaps.bundled();
    private static final RoleCatalog ROLES = RoleCatalog.standard();
    private static final List<PlayerId> PLAYERS =
            IntStream.rangeClosed(1, 5).mapToObj(i -> PlayerId.of("p" + i)).toList();

    private final GameFactory factory = new GameFactory(new RoleAssigner(new Random(1)),
            new SpawnAssigner(new Random(1)), MAPS, ROLES, new MutableClock(), new Random(1));

    private static GameConfiguration configuration(String map, Map<String, Integer> roles) {
        return new GameConfiguration(GameId.of("g1"), map, PLAYERS, roles, 45);
    }

    @Test
    void createsAGameOnTheChosenMapWithTheChosenRoles() {
        Game game = factory.create(configuration("village", Map.of("villager", 3, "werewolf", 2)));

        assertEquals(GameId.of("g1"), game.id());
        assertEquals("village", game.map().name());
        assertEquals(Duration.ofSeconds(45), game.phaseDuration());
        assertFalse(game.isOver());
        GameStart start = game.start();
        assertEquals(PLAYERS, List.copyOf(start.roles().keySet()));
        assertEquals(3, start.roles().values().stream().filter(StandardRoles.VILLAGER::equals).count());
        assertEquals(2, start.roles().values().stream().filter(StandardRoles.WEREWOLF::equals).count());
        start.roles().forEach((player, role) -> assertEquals(role.baseTeam(), start.teams().get(player)));
        assertEquals(2, start.teams().values().stream().filter(Team.WEREWOLF::equals).count());
        List<String> places = start.positions().values().stream().sorted().toList();
        List<String> expected = MAPS.find("village").orElseThrow().spawnsFor(5).orElseThrow().stream().sorted().toList();
        assertEquals(expected, places);
    }

    @Test
    void givesTheChosenMoveCooldownOrTheDefaultOne() {
        Map<String, Integer> roles = Map.of("villager", 3, "werewolf", 2);

        assertEquals(Duration.ofSeconds(20), factory.create(configuration("village", roles)).moveCooldown());
        assertEquals(Duration.ofSeconds(7), factory.create(
                new GameConfiguration(GameId.of("g1"), "village", PLAYERS, roles, 45, 7)).moveCooldown());
    }

    @Test
    void refusesAnUnknownMap() {
        assertThrows(IllegalArgumentException.class,
                () -> factory.create(configuration("atlantis", Map.of("villager", 3, "werewolf", 2))));
    }

    @Test
    void refusesAnUnknownRole() {
        assertThrows(IllegalArgumentException.class,
                () -> factory.create(configuration("village", Map.of("villager", 3, "necromancer", 2))));
    }

    @Test
    void refusesAPlayerCountTheMapDoesNotSupport() {
        assertThrows(IllegalArgumentException.class,
                () -> factory.create(configuration("hamlet", Map.of("villager", 3, "werewolf", 2))));
    }

    @Test
    void validatesItsDependencies() {
        RoleAssigner roles = new RoleAssigner(new Random());
        SpawnAssigner spawns = new SpawnAssigner(new Random());
        MutableClock clock = new MutableClock();
        Random random = new Random();
        assertThrows(NullPointerException.class, () -> new GameFactory(null, spawns, MAPS, ROLES, clock, random));
        assertThrows(NullPointerException.class, () -> new GameFactory(roles, null, MAPS, ROLES, clock, random));
        assertThrows(NullPointerException.class, () -> new GameFactory(roles, spawns, null, ROLES, clock, random));
        assertThrows(NullPointerException.class, () -> new GameFactory(roles, spawns, MAPS, null, clock, random));
        assertThrows(NullPointerException.class, () -> new GameFactory(roles, spawns, MAPS, ROLES, null, random));
        assertThrows(NullPointerException.class, () -> new GameFactory(roles, spawns, MAPS, ROLES, clock, null));
    }
}
