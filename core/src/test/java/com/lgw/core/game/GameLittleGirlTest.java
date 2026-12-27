package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The little girl: {@link Ability#COUNT_PLAYERS}, on the test line map {@code a (10) — b (1) — c (10)}.
 */
class GameLittleGirlTest {

    private static final PlayerId GIRL = PlayerId.of("girl");
    private static final PlayerId WOLF = PlayerId.of("wolf");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");

    private MutableClock clock;
    private Game game;

    /** The little girl and the werewolf on {@code a}, V1 on {@code b}, V2 on {@code c}. */
    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(GIRL, StandardRoles.LITTLE_GIRL);
        roles.put(WOLF, StandardRoles.WEREWOLF);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        positions.put(GIRL, "a");
        positions.put(WOLF, "a");
        positions.put(V1, "b");
        positions.put(V2, "c");
        game = TestGames.game(GameId.of("g1"), roles, positions, clock);
    }

    private EventOutcome count() {
        return game.apply(new UseAbilityEvent(GIRL, Ability.COUNT_PLAYERS, null));
    }

    private static EventOutcome counted(int a, int b, int c) {
        return EventOutcome.applied(new GameUpdate.PlayersCounted(GIRL, Map.of("a", a, "b", b, "c", c)));
    }

    @Test
    void countsThePlayersOfEveryPlaceDuringTheNight() {
        game.advancePhase();

        EventOutcome outcome = count();

        assertEquals(counted(2, 1, 1), outcome);
        assertEquals(List.of("a", "b", "c"),
                List.copyOf(((GameUpdate.PlayersCounted) outcome.updates().getFirst()).counts().keySet()), "map order");
    }

    @Test
    void theCountsFollowMovesAndDeathsAndKeepTheEmptyPlaces() {
        game.advancePhase();
        clock.advance(MovementRules.DEFAULT_MOVE_COOLDOWN);
        assertTrue(game.apply(new MovePlayerEvent(V1, "a")).accepted());
        assertEquals(counted(3, 0, 1), count());

        game.apply(new KillPlayerEvent(V2));
        assertEquals(counted(3, 0, 0), count());
    }

    @Test
    void unlimitedButOnlyDuringTheNight() {
        assertEquals(EventOutcome.rejected("COUNT_PLAYERS can only be used during the night"), count());

        game.advancePhase();
        for (int i = 0; i < 5; i++) {
            assertTrue(count().accepted());
        }
    }

    @Test
    void aVillagerCannotCountPlayers() {
        game.advancePhase();

        assertEquals(EventOutcome.rejected("role villager cannot use COUNT_PLAYERS"),
                game.apply(new UseAbilityEvent(V1, Ability.COUNT_PLAYERS, null)));
    }
}
