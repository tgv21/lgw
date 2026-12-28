package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every two days, every place gains a seat.
 */
class GameEnlargementTest {

    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId W1 = PlayerId.of("w1");

    private final Game game = TestGames.game(GameId.of("g1"), new LinkedHashMap<>(Map.of(V1, StandardRoles.VILLAGER,
            V2, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF)), new MutableClock());

    @Test
    void everyPlaceGainsASeatOnDaysThreeFiveAndSeven() {
        List<String> enlargements = new ArrayList<>();
        while (game.day() < 8) {
            game.advancePhase().forEach(update -> {
                if (update instanceof GameUpdate.PlacesEnlarged enlarged) {
                    enlargements.add(game.phase() + " " + game.day() + ": +" + enlarged.extraCapacity());
                }
            });
        }
        assertEquals(List.of(Phase.DAY + " 3: +1", "DAY 5: +2", "DAY 7: +3"), enlargements);
    }

    @Test
    void aBlockedPlaceOpensOnDayThree() {
        assertTrue(game.apply(new MovePlayerEvent(V1, "b")).accepted());
        EventOutcome full = EventOutcome.rejected("place b is full");
        assertEquals(full, game.apply(new MovePlayerEvent(V2, "b")));
        for (int phase = 0; phase < 3; phase++) {
            game.advancePhase();
        }
        assertEquals(full, game.apply(new MovePlayerEvent(V2, "b")), "night 2");

        game.advancePhase();

        assertTrue(game.apply(new MovePlayerEvent(V2, "b")).accepted());
        assertEquals(2, game.occupancy("b"));
        assertEquals(full, game.apply(new MovePlayerEvent(W1, "b")));
    }
}
