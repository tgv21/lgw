package com.lgw.core.role;

import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UsageLimitTest {

    private static final GameTime DAY_1 = new GameTime(1, Phase.DAY);
    private static final GameTime NIGHT_1 = new GameTime(1, Phase.NIGHT);
    private static final GameTime DAY_2 = new GameTime(2, Phase.DAY);
    private static final GameTime NIGHT_2 = new GameTime(2, Phase.NIGHT);

    @Test
    void unlimitedAlwaysAllows() {
        UsageLimit limit = UsageLimit.unlimited();

        assertEquals(Integer.MAX_VALUE, limit.remainingUses(List.of(), NIGHT_1));
        assertEquals(Integer.MAX_VALUE, limit.remainingUses(List.of(NIGHT_1, NIGHT_1, NIGHT_1), NIGHT_1));
        assertTrue(limit.allows(List.of(NIGHT_1, NIGHT_1), NIGHT_1));
        assertEquals("unlimited", limit.description());
        assertSame(UsageLimit.unlimited(), limit);
    }

    @Test
    void perPhaseCountsOnlyTheUsesOfTheCurrentPhase() {
        UsageLimit limit = UsageLimit.perPhase(1);

        assertEquals(1, limit.remainingUses(List.of(), NIGHT_1));
        assertEquals(0, limit.remainingUses(List.of(NIGHT_1), NIGHT_1));
        assertFalse(limit.allows(List.of(NIGHT_1), NIGHT_1));
        assertTrue(limit.allows(List.of(NIGHT_1), DAY_2), "a new phase starts a new count");
        assertTrue(limit.allows(List.of(NIGHT_1), NIGHT_2), "a new night starts a new count");
        assertTrue(limit.allows(List.of(DAY_1), NIGHT_1), "the day and the night of a day are apart");
        assertEquals("1 per phase", limit.description());
    }

    @Test
    void perPhaseAllowsSeveralUsesUpToItsMaximum() {
        UsageLimit limit = UsageLimit.perPhase(3);

        assertEquals(2, limit.remainingUses(List.of(DAY_1, NIGHT_1), NIGHT_1));
        assertEquals(1, limit.remainingUses(List.of(NIGHT_1, NIGHT_1), NIGHT_1));
        assertEquals(0, limit.remainingUses(List.of(NIGHT_1, NIGHT_1, NIGHT_1), NIGHT_1));
        assertEquals("3 per phase", limit.description());
    }

    @Test
    void perGameCountsEveryUse() {
        UsageLimit limit = UsageLimit.perGame(2);

        assertEquals(2, limit.remainingUses(List.of(), DAY_1));
        assertEquals(1, limit.remainingUses(List.of(NIGHT_1), NIGHT_2));
        assertEquals(0, limit.remainingUses(List.of(DAY_1, NIGHT_1), NIGHT_2));
        assertFalse(limit.allows(List.of(DAY_1, NIGHT_1), NIGHT_2));
        assertEquals("2 per game", limit.description());
    }

    @Test
    void remainingUsesNeverGoNegative() {
        assertEquals(0, UsageLimit.perGame(1).remainingUses(List.of(DAY_1, NIGHT_1, DAY_2), NIGHT_2));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void countingLimitsNeedAPositiveMaximum(int maxUses) {
        assertThrows(IllegalArgumentException.class, () -> UsageLimit.perPhase(maxUses));
        assertThrows(IllegalArgumentException.class, () -> UsageLimit.perGame(maxUses));
    }

    @Test
    void countingLimitsAreValues() {
        assertEquals(UsageLimit.perPhase(1), new PerPhaseLimit(1));
        assertEquals(UsageLimit.perPhase(1).hashCode(), new PerPhaseLimit(1).hashCode());
        assertNotEquals(UsageLimit.perPhase(1), UsageLimit.perPhase(2));
        assertNotEquals(UsageLimit.perPhase(1), UsageLimit.perGame(1));
        assertEquals(1, ((CountingLimit) UsageLimit.perPhase(1)).maxUses());
        assertEquals("UsageLimit[1 per phase]", UsageLimit.perPhase(1).toString());
    }

    @Test
    void aNewKindOfLimitOnlyDefinesItsWindow() {
        CountingLimit perDay = new CountingLimit(1) {
            @Override
            protected boolean sameWindow(GameTime use, GameTime now) {
                return use.day() == now.day();
            }

            @Override
            protected String windowName() {
                return "day";
            }
        };

        assertFalse(perDay.allows(List.of(DAY_1), NIGHT_1));
        assertTrue(perDay.allows(List.of(DAY_1), DAY_2));
        assertEquals("1 per day", perDay.description());
    }

    @Test
    void countingLimitsRequireTheCurrentMoment() {
        assertThrows(NullPointerException.class, () -> UsageLimit.perPhase(1).remainingUses(List.of(), null));
    }

    @Test
    void everyOtherPhaseAllowsOnceAPhaseButNotTheSamePhaseOfTheNextDay() {
        UsageLimit limit = UsageLimit.everyOtherPhase();
        GameTime night3 = new GameTime(3, Phase.NIGHT);

        assertEquals(1, limit.remainingUses(List.of(), NIGHT_1));
        assertEquals(0, limit.remainingUses(List.of(NIGHT_1), NIGHT_1), "once a phase");
        assertEquals(0, limit.remainingUses(List.of(NIGHT_1), NIGHT_2), "not two nights in a row");
        assertEquals(1, limit.remainingUses(List.of(NIGHT_1), night3), "again after a night without it");
        assertEquals(1, limit.remainingUses(List.of(NIGHT_1), DAY_2), "the days do not count against the nights");
        assertEquals(1, limit.remainingUses(List.of(DAY_1), NIGHT_1));
        assertEquals(0, limit.remainingUses(List.of(DAY_1), DAY_2));
        assertFalse(limit.allows(List.of(DAY_1, NIGHT_2), NIGHT_2));
        assertEquals("1 per phase, not two days in a row", limit.description());
        assertEquals("UsageLimit[1 per phase, not two days in a row]", limit.toString());
        assertSame(UsageLimit.everyOtherPhase(), limit);
        assertThrows(NullPointerException.class, () -> limit.remainingUses(List.of(), null));
    }
}
