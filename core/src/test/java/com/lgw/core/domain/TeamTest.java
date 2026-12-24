package com.lgw.core.domain;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TeamTest {

    @ParameterizedTest
    @EnumSource(Team.class)
    void resolvesEveryTeamFromItsName(Team team) {
        assertEquals(Optional.of(team), Team.fromName(team.name()));
    }

    @Test
    void knowsTheMinimalTeams() {
        assertEquals(Optional.of(Team.VILLAGER), Team.fromName("VILLAGER"));
        assertEquals(Optional.of(Team.WEREWOLF), Team.fromName("WEREWOLF"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"villager", "Werewolf", "WITCH", " VILLAGER"})
    void rejectsUnknownNames(String name) {
        assertEquals(Optional.empty(), Team.fromName(name));
    }

    @Test
    void onlySoloPlayersPlayAlone() {
        assertEquals(Optional.of(Team.SOLO), Team.fromName("SOLO"));
        assertTrue(Team.SOLO.isSolo());
        assertFalse(Team.VILLAGER.isSolo());
        assertFalse(Team.WEREWOLF.isSolo());
    }

    @Test
    void eachCoupleIsASideButNotASoloPlayer() {
        assertEquals(Optional.of(Team.COUPLE), Team.fromName("COUPLE"));
        assertFalse(Team.COUPLE.isSolo());
    }
}
