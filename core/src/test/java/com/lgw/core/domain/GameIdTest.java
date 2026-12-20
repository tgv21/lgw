package com.lgw.core.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GameIdTest {

    @Test
    void keepsItsValue() {
        assertEquals("g1", GameId.of("g1").value());
        assertEquals("g1", GameId.of("g1").toString());
    }

    @Test
    void isComparedByValue() {
        assertEquals(GameId.of("g1"), new GameId("g1"));
        assertNotEquals(GameId.of("g1"), GameId.of("g2"));
    }

    @Test
    void rejectsNull() {
        assertThrows(NullPointerException.class, () -> GameId.of(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void rejectsBlank(String value) {
        assertThrows(IllegalArgumentException.class, () -> GameId.of(value));
    }
}
