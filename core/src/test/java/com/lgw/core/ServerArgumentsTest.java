package com.lgw.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ServerArgumentsTest {

    @Test
    void parsesThePort() {
        assertEquals(9000, ServerArguments.parsePort(new String[]{"9000"}));
        assertEquals(9000, ServerArguments.parsePort(new String[]{" 9000 "}));
        assertEquals(1, ServerArguments.parsePort(new String[]{"1"}));
        assertEquals(65535, ServerArguments.parsePort(new String[]{"65535"}));
    }

    @Test
    void requiresExactlyOneArgument() {
        assertEquals(ServerArguments.USAGE,
                assertThrows(IllegalArgumentException.class, () -> ServerArguments.parsePort(null)).getMessage());
        assertEquals(ServerArguments.USAGE,
                assertThrows(IllegalArgumentException.class, () -> ServerArguments.parsePort(new String[0])).getMessage());
        assertThrows(IllegalArgumentException.class, () -> ServerArguments.parsePort(new String[]{"9000", "9001"}));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "", "90.5", "0x10"})
    void rejectsNonNumericPorts(String port) {
        assertThrows(IllegalArgumentException.class, () -> ServerArguments.parsePort(new String[]{port}));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "65536", "100000"})
    void rejectsOutOfRangePorts(String port) {
        assertThrows(IllegalArgumentException.class, () -> ServerArguments.parsePort(new String[]{port}));
    }
}
