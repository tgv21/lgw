package com.lgw.core.role;

import com.lgw.core.domain.Team;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoleTest {

    private static final AbilityGrant KILL_ONCE = new AbilityGrant(Ability.NIGHT_KILL, UsageLimit.perGame(1));

    @Test
    void keepsItsNameBaseTeamAndAbilities() {
        Role role = new Role("hunter", Team.VILLAGER, List.of(KILL_ONCE));

        assertEquals("hunter", role.name());
        assertEquals(Team.VILLAGER, role.baseTeam());
        assertEquals(List.of(KILL_ONCE), role.abilities());
        assertTrue(role.has(Ability.NIGHT_KILL));
        assertEquals(Optional.of(KILL_ONCE), role.grant(Ability.NIGHT_KILL));
    }

    @Test
    void mayHaveNoAbility() {
        Role role = new Role("peasant", Team.VILLAGER, List.of());

        assertFalse(role.has(Ability.NIGHT_KILL));
        assertEquals(Optional.empty(), role.grant(Ability.NIGHT_KILL));
    }

    @Test
    void copiesItsAbilities() {
        List<AbilityGrant> abilities = new ArrayList<>(List.of(KILL_ONCE));
        Role role = new Role("hunter", Team.VILLAGER, abilities);
        abilities.clear();

        assertEquals(List.of(KILL_ONCE), role.abilities());
        assertThrows(UnsupportedOperationException.class, () -> role.abilities().clear());
    }

    @Test
    void requiresANameATeamAndAbilities() {
        assertThrows(NullPointerException.class, () -> new Role(null, Team.VILLAGER, List.of()));
        assertThrows(NullPointerException.class, () -> new Role("x", null, List.of()));
        assertThrows(NullPointerException.class, () -> new Role("x", Team.VILLAGER, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void rejectsBlankNames(String name) {
        assertThrows(IllegalArgumentException.class, () -> new Role(name, Team.VILLAGER, List.of()));
    }

    @Test
    void rejectsDuplicateAbilities() {
        assertThrows(IllegalArgumentException.class,
                () -> new Role("x", Team.WEREWOLF, List.of(KILL_ONCE, KILL_ONCE)));
    }

    @Test
    void rejectsTheSameAbilityGrantedTwiceWithDifferentLimits() {
        assertThrows(IllegalArgumentException.class, () -> new Role("x", Team.WEREWOLF,
                List.of(KILL_ONCE, AbilityGrant.unlimited(Ability.NIGHT_KILL))));
    }
}
