package com.lgw.core.role;

import com.lgw.core.domain.Team;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class StandardRolesTest {

    @Test
    void theVillagerHasNoPower() {
        assertEquals("villager", StandardRoles.VILLAGER.name());
        assertEquals(Team.VILLAGER, StandardRoles.VILLAGER.baseTeam());
        assertEquals(List.of(), StandardRoles.VILLAGER.abilities());
    }

    @Test
    void theWerewolfKillsOncePerNight() {
        assertEquals("werewolf", StandardRoles.WEREWOLF.name());
        assertEquals(Team.WEREWOLF, StandardRoles.WEREWOLF.baseTeam());
        assertEquals(List.of(new AbilityGrant(Ability.NIGHT_KILL, UsageLimit.perPhase(1))),
                StandardRoles.WEREWOLF.abilities());
    }

    @Test
    void listsEveryStandardRole() {
        assertEquals(List.of(StandardRoles.VILLAGER, StandardRoles.WEREWOLF), StandardRoles.ALL);
    }

    @ParameterizedTest
    @EnumSource(Ability.class)
    void everyAbilityIsDescribedAndResolvable(Ability ability) {
        assertFalse(ability.description().isBlank());
        assertEquals(Optional.of(ability), Ability.fromName(ability.name()));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"night_kill", "FLY"})
    void unknownAbilityNamesResolveToNothing(String name) {
        assertEquals(Optional.empty(), Ability.fromName(name));
    }
}
