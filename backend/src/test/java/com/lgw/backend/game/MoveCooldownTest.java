package com.lgw.backend.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lgw.backend.game.GameExceptions.InvalidSettingException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MoveCooldownTest {

    @ParameterizedTest
    @ValueSource(ints = {1, 20, 89, 90})
    void keepsAChoiceFromOneSecondToThePhaseDuration(int chosen) {
        assertThat(MoveCooldown.resolve(chosen, 20, 90)).isEqualTo(chosen);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0})
    void refusesLessThanOneSecond(int chosen) {
        assertThatThrownBy(() -> MoveCooldown.resolve(chosen, 20, 90)).isInstanceOf(InvalidSettingException.class)
                .hasMessage("moveCooldownSeconds must be at least 1 second");
    }

    @Test
    void refusesMoreThanAPhase() {
        assertThatThrownBy(() -> MoveCooldown.resolve(91, 20, 90)).isInstanceOf(InvalidSettingException.class)
                .hasMessage("moveCooldownSeconds must be at most 90 seconds (the duration of a phase)");
    }

    @Test
    void theDefaultOneIsBroughtWithinTheBounds() {
        assertThat(MoveCooldown.resolve(null, 20, 90)).isEqualTo(20);
        assertThat(MoveCooldown.resolve(null, 300, 90)).isEqualTo(90);
        assertThat(MoveCooldown.resolve(null, 0, 90)).isEqualTo(1);
    }
}
