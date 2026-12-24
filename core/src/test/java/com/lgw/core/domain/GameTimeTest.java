package com.lgw.core.domain;

import java.util.List;
import java.util.Collections;
import java.util.ArrayList;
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

    @Test
    void theNightFollowsTheDayAndTheNextDayFollowsTheNight() {
        assertEquals(new GameTime(2, Phase.NIGHT), new GameTime(2, Phase.DAY).next());
        assertEquals(new GameTime(3, Phase.DAY), new GameTime(2, Phase.NIGHT).next());
    }

    @Test
    void isOrderedChronologically() {
        List<GameTime> times = new ArrayList<>(List.of(new GameTime(2, Phase.NIGHT), new GameTime(1, Phase.NIGHT),
                new GameTime(2, Phase.DAY), new GameTime(1, Phase.DAY)));
        Collections.sort(times);

        assertEquals(List.of(new GameTime(1, Phase.DAY), new GameTime(1, Phase.NIGHT), new GameTime(2, Phase.DAY),
                new GameTime(2, Phase.NIGHT)), times);
        assertEquals(0, new GameTime(2, Phase.DAY).compareTo(new GameTime(2, Phase.DAY)));
    }
}
