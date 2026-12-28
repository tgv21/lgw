package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.TestMaps;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GameSetupTest {

    private static final GameId G1 = GameId.of("g1");
    private static final PlayerId P1 = PlayerId.of("p1");
    private static final PlayerId P2 = PlayerId.of("p2");
    private static final MapDefinition LINE = TestMaps.line();
    private static final Duration PHASE = Duration.ofSeconds(10);

    @Test
    void ordersThePositionsLikeTheRoles() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(P2, StandardRoles.VILLAGER);
        roles.put(P1, StandardRoles.WEREWOLF);
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        positions.put(P1, "a");
        positions.put(P2, "c");

        GameSetup setup = new GameSetup(G1, roles, LINE, positions, PHASE);

        assertEquals(List.of(P2, P1), List.copyOf(setup.positions().keySet()));
        assertEquals(List.of(P2, P1), List.copyOf(setup.roles().keySet()));
    }

    @Test
    void isImmutable() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>(Map.of(P1, StandardRoles.VILLAGER));
        GameSetup setup = new GameSetup(G1, roles, LINE, Map.of(P1, "a"), PHASE);
        roles.put(P2, StandardRoles.WEREWOLF);

        assertEquals(1, setup.roles().size());
        assertThrows(UnsupportedOperationException.class, () -> setup.roles().put(P2, StandardRoles.WEREWOLF));
        assertThrows(UnsupportedOperationException.class, () -> setup.positions().put(P2, "a"));
    }

    @Test
    void requiresEverything() {
        Map<PlayerId, Role> roles = Map.of(P1, StandardRoles.VILLAGER);
        Map<PlayerId, String> positions = Map.of(P1, "a");
        assertThrows(NullPointerException.class, () -> new GameSetup(null, roles, LINE, positions, PHASE));
        assertThrows(NullPointerException.class, () -> new GameSetup(G1, null, LINE, positions, PHASE));
        assertThrows(NullPointerException.class, () -> new GameSetup(G1, roles, null, positions, PHASE));
        assertThrows(NullPointerException.class, () -> new GameSetup(G1, roles, LINE, null, PHASE));
        assertThrows(NullPointerException.class, () -> new GameSetup(G1, roles, LINE, positions, null));
    }

    @Test
    void requiresAtLeastOnePlayer() {
        assertThrows(IllegalArgumentException.class, () -> new GameSetup(G1, Map.of(), LINE, Map.of(), PHASE));
    }

    @Test
    void requiresOnePlacePerPlayer() {
        Map<PlayerId, Role> roles = Map.of(P1, StandardRoles.VILLAGER, P2, StandardRoles.WEREWOLF);

        assertThrows(IllegalArgumentException.class, () -> new GameSetup(G1, roles, LINE, Map.of(P1, "a"), PHASE));
        assertThrows(IllegalArgumentException.class,
                () -> new GameSetup(G1, roles, LINE, Map.of(P1, "a", P2, "a", PlayerId.of("x"), "a"), PHASE));
    }

    @Test
    void requiresAPositivePhaseDuration() {
        Map<PlayerId, Role> roles = Map.of(P1, StandardRoles.VILLAGER);
        Map<PlayerId, String> positions = Map.of(P1, "a");

        assertThrows(IllegalArgumentException.class, () -> new GameSetup(G1, roles, LINE, positions, Duration.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> new GameSetup(G1, roles, LINE, positions, Duration.ofSeconds(-1)));
    }

    @Test
    void requiresAMoveCooldownWithinThePhase() {
        Map<PlayerId, Role> roles = Map.of(P1, StandardRoles.VILLAGER);
        Map<PlayerId, String> positions = Map.of(P1, "a");

        assertEquals(PHASE, new GameSetup(G1, roles, LINE, positions, PHASE, PHASE).moveCooldown());
        assertThrows(NullPointerException.class, () -> new GameSetup(G1, roles, LINE, positions, PHASE, null));
        for (Duration refused : List.of(Duration.ZERO, Duration.ofSeconds(-1), PHASE.plusMillis(1))) {
            assertThrows(IllegalArgumentException.class,
                    () -> new GameSetup(G1, roles, LINE, positions, PHASE, refused));
        }
    }
}
