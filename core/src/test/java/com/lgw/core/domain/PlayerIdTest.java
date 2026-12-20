package com.lgw.core.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlayerIdTest {

    @Test
    void keepsItsValue() {
        assertEquals("p1", PlayerId.of("p1").value());
        assertEquals("p1", PlayerId.of("p1").toString());
    }

    @Test
    void isComparedByValue() {
        assertEquals(PlayerId.of("p1"), new PlayerId("p1"));
        assertEquals(PlayerId.of("p1").hashCode(), new PlayerId("p1").hashCode());
        assertNotEquals(PlayerId.of("p1"), PlayerId.of("p2"));
    }

    @Test
    void rejectsNull() {
        assertThrows(NullPointerException.class, () -> PlayerId.of(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t", "\n"})
    void rejectsBlank(String value) {
        assertThrows(IllegalArgumentException.class, () -> PlayerId.of(value));
    }
}
