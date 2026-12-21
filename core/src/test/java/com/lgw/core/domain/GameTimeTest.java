package com.lgw.core.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GameTimeTest {

    @Test
    void keepsItsDayAndPhase() {
        GameTime time = new GameTime(3, Phase.NIGHT);

        assertEquals(3, time.day());
        assertEquals(Phase.NIGHT, time.phase());
    }

    @Test
    void isAValue() {
        assertEquals(new GameTime(2, Phase.DAY), new GameTime(2, Phase.DAY));
        assertNotEquals(new GameTime(2, Phase.DAY), new GameTime(2, Phase.NIGHT));
        assertNotEquals(new GameTime(2, Phase.NIGHT), new GameTime(3, Phase.NIGHT));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void rejectsDaysBeforeTheFirst(int day) {
        assertThrows(IllegalArgumentException.class, () -> new GameTime(day, Phase.DAY));
    }

    @Test
    void requiresAPhase() {
        assertThrows(NullPointerException.class, () -> new GameTime(1, null));
    }
}
