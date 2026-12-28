package com.lgw.backend.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CorePortArgumentTest {

    @Test
    void positionalPortBecomesProperty() {
        assertThat(CorePortArgument.normalize(new String[] {"9000"}))
                .containsExactly("--lgw.core.port=9000");
    }

    @Test
    void optionsAreKeptInOrder() {
        assertThat(CorePortArgument.normalize(new String[] {"--server.port=8081", "9000", "--debug"}))
                .containsExactly("--server.port=8081", "--lgw.core.port=9000", "--debug");
    }

    @Test
    void explicitPropertyIsKeptAsIs() {
        assertThat(CorePortArgument.normalize(new String[] {"--lgw.core.port=9100"}))
                .containsExactly("--lgw.core.port=9100");
    }

    @Test
    void noArgumentsGivesEmptyArray() {
        assertThat(CorePortArgument.normalize(new String[0])).isEmpty();
        assertThat(CorePortArgument.normalize(null)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "0", "65536", "-", "9000x"})
    void invalidPortIsRejected(String value) {
        assertThatThrownBy(() -> CorePortArgument.parsePort(value))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nonNumericPositionalArgumentIsRejected() {
        assertThatThrownBy(() -> CorePortArgument.normalize(new String[] {"core"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must be a number");
    }

    @Test
    void twoPositionalPortsAreRejected() {
        assertThatThrownBy(() -> CorePortArgument.normalize(new String[] {"9000", "9001"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Only one core port");
    }

    @Test
    void boundaryPortsAreAccepted() {
        assertThat(CorePortArgument.parsePort("1")).isEqualTo(1);
        assertThat(CorePortArgument.parsePort("65535")).isEqualTo(65535);
    }
}
