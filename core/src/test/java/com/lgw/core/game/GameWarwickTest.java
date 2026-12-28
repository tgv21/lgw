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
 * Warwick: {@link Ability#SPOT_LONERS}, plus what every werewolf can do, on the test line map
 * {@code a (10) — b (1) — c (10)}.
 */
class GameWarwickTest {

    private static final PlayerId WARWICK = PlayerId.of("warwick");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");

    private MutableClock clock;
    private Game game;

    /** Warwick and V1 on {@code a}, V2 alone on {@code b}, V3 alone on {@code c}. */
    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(WARWICK, StandardRoles.WARWICK);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        positions.put(WARWICK, "a");
        positions.put(V1, "a");
        positions.put(V2, "b");
        positions.put(V3, "c");
        game = TestGames.game(GameId.of("g1"), roles, positions, clock);
    }

    private EventOutcome spot() {
        return game.apply(new UseAbilityEvent(WARWICK, Ability.SPOT_LONERS, null));
    }

    @Test
    void listsThePlacesWithExactlyOnePlayerDuringTheNight() {
        game.advancePhase();

        assertEquals(EventOutcome.applied(new GameUpdate.LonersSpotted(WARWICK, List.of("b", "c"))), spot());
    }

    @Test
    void theListFollowsMovesAndDeaths() {
        game.advancePhase();
        game.apply(new KillPlayerEvent(V1));
        assertEquals(List.of(new GameUpdate.LonersSpotted(WARWICK, List.of("a", "b", "c"))), spot().updates(),
                "Warwick counts himself when alone");

        clock.advance(MovementRules.DEFAULT_MOVE_COOLDOWN);
        assertTrue(game.apply(new MovePlayerEvent(V2, "c")).accepted());
        assertEquals(List.of(new GameUpdate.LonersSpotted(WARWICK, List.of("a"))), spot().updates());
    }

    @Test
    void anEmptyListWhenNobodyIsAlone() {
        game.advancePhase();
        clock.advance(MovementRules.DEFAULT_MOVE_COOLDOWN);
        assertTrue(game.apply(new MovePlayerEvent(V2, "a")).accepted());
        game.apply(new KillPlayerEvent(V3));

        assertEquals(List.of(new GameUpdate.LonersSpotted(WARWICK, List.of())), spot().updates());
    }

    @Test
    void unlimitedButOnlyDuringTheNight() {
        assertEquals(EventOutcome.rejected("SPOT_LONERS can only be used during the night"), spot());

        game.advancePhase();
        for (int i = 0; i < 5; i++) {
            assertTrue(spot().accepted());
        }
    }

    @Test
    void warwickIsAFastWerewolf() {
        assertEquals(3, game.player(WARWICK).orElseThrow().speed());
        game.advancePhase();
        assertEquals(4, game.player(WARWICK).orElseThrow().speed());
        assertTrue(game.apply(new UseAbilityEvent(WARWICK, Ability.MARK, V1)).accepted());
    }

    @Test
    void aVillagerCannotSpotLoners() {
        game.advancePhase();

        assertEquals(EventOutcome.rejected("role villager cannot use SPOT_LONERS"),
                game.apply(new UseAbilityEvent(V1, Ability.SPOT_LONERS, null)));
    }
}
