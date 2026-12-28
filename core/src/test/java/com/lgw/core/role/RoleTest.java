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

    private static final AbilityGrant KILL_ONCE = new AbilityGrant(Ability.MARK, UsageLimit.perGame(1));

    @Test
    void keepsItsNameBaseTeamDefaultSpeedAndAbilities() {
        Role role = new Role("hunter", Team.VILLAGER, 3, List.of(KILL_ONCE));

        assertEquals("hunter", role.name());
        assertEquals(Team.VILLAGER, role.baseTeam());
        assertEquals(3, role.defaultSpeed());
        assertEquals(List.of(KILL_ONCE), role.abilities());
        assertTrue(role.has(Ability.MARK));
        assertEquals(Optional.of(KILL_ONCE), role.grant(Ability.MARK));
    }

    @Test
    void grantsTheAbilitiesOfItsPackagesThenItsOwn() {
        Role role = new Role("x", Team.SOLO, 1, List.of(AbilityPackage.WEREWOLF),
                List.of(AbilityGrant.unlimited(Ability.VOTE)));

        assertEquals(List.of(AbilityPackage.WEREWOLF), role.packages());
        assertEquals(List.of(AbilityGrant.unlimited(Ability.VOTE)), role.ownAbilities());
        assertEquals(List.of(AbilityGrant.unlimited(Ability.MARK), AbilityGrant.passive(Ability.NIGHT_SPEED),
                AbilityGrant.unlimited(Ability.VOTE)), role.abilities());
        assertTrue(role.has(Ability.MARK));
        assertEquals(Optional.of(AbilityGrant.passive(Ability.NIGHT_SPEED)), role.grant(Ability.NIGHT_SPEED));
    }

    @Test
    void hasNoPackageUnlessGiven() {
        assertEquals(List.of(), new Role("x", Team.WEREWOLF, 1, List.of(KILL_ONCE)).packages());
    }

    @Test
    void copiesItsPackages() {
        List<AbilityPackage> packages = new ArrayList<>(List.of(AbilityPackage.WEREWOLF));
        Role role = new Role("x", Team.WEREWOLF, 1, packages, List.of());
        packages.clear();

        assertEquals(List.of(AbilityPackage.WEREWOLF), role.packages());
        assertThrows(UnsupportedOperationException.class, () -> role.packages().clear());
        assertThrows(NullPointerException.class, () -> new Role("x", Team.WEREWOLF, 1, null, List.of()));
    }

    @Test
    void rejectsAnAbilityAlreadyInAPackageAndTheSamePackageTwice() {
        assertThrows(IllegalArgumentException.class, () -> new Role("x", Team.WEREWOLF, 1,
                List.of(AbilityPackage.WEREWOLF), List.of(KILL_ONCE)));
        assertThrows(IllegalArgumentException.class, () -> new Role("x", Team.WEREWOLF, 1,
                List.of(AbilityPackage.WEREWOLF, AbilityPackage.WEREWOLF), List.of()));
    }

    @Test
    void mayHaveNoAbility() {
        Role role = new Role("peasant", Team.VILLAGER, 1, List.of());

        assertFalse(role.has(Ability.MARK));
        assertEquals(Optional.empty(), role.grant(Ability.MARK));
    }

    @Test
    void copiesItsAbilities() {
        List<AbilityGrant> abilities = new ArrayList<>(List.of(KILL_ONCE));
        Role role = new Role("hunter", Team.VILLAGER, 1, abilities);
        abilities.clear();

        assertEquals(List.of(KILL_ONCE), role.abilities());
        assertThrows(UnsupportedOperationException.class, () -> role.abilities().clear());
    }

    @Test
    void requiresANameATeamAndAbilities() {
        assertThrows(NullPointerException.class, () -> new Role(null, Team.VILLAGER, 1, List.of()));
        assertThrows(NullPointerException.class, () -> new Role("x", null, 1, List.of()));
        assertThrows(NullPointerException.class, () -> new Role("x", Team.VILLAGER, 1, null));
    }

    @Test
    void mayNotMoveAtAll() {
        assertEquals(0, new Role("statue", Team.VILLAGER, 0, List.of()).defaultSpeed());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, -5, Integer.MIN_VALUE})
    void rejectsNegativeDefaultSpeeds(int speed) {
        assertThrows(IllegalArgumentException.class, () -> new Role("x", Team.VILLAGER, speed, List.of()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void rejectsBlankNames(String name) {
        assertThrows(IllegalArgumentException.class, () -> new Role(name, Team.VILLAGER, 1, List.of()));
    }

    @Test
    void rejectsDuplicateAbilities() {
        assertThrows(IllegalArgumentException.class,
                () -> new Role("x", Team.WEREWOLF, 1, List.of(KILL_ONCE, KILL_ONCE)));
    }

    @Test
    void rejectsTheSameAbilityGrantedTwiceWithDifferentLimits() {
        assertThrows(IllegalArgumentException.class, () -> new Role("x", Team.WEREWOLF, 1,
                List.of(KILL_ONCE, AbilityGrant.unlimited(Ability.MARK))));
    }
}
