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
import static org.junit.jupiter.api.Assertions.assertTrue;

class StandardRolesTest {

    @Test
    void theVillagerOnlyVotes() {
        assertEquals("villager", StandardRoles.VILLAGER.name());
        assertEquals(Team.VILLAGER, StandardRoles.VILLAGER.baseTeam());
        assertEquals(List.of(AbilityGrant.unlimited(Ability.VOTE)), StandardRoles.VILLAGER.abilities());
    }

    @Test
    void theIdiotPlaysForTheVillageButCannotVote() {
        assertEquals("idiot", StandardRoles.IDIOT.name());
        assertEquals(Team.VILLAGER, StandardRoles.IDIOT.baseTeam());
        assertFalse(StandardRoles.IDIOT.has(Ability.VOTE));
        assertEquals(List.of(), StandardRoles.IDIOT.abilities());
    }

    @Test
    void theWerewolfMarksVotesAndIsFasterAtNight() {
        assertEquals("werewolf", StandardRoles.WEREWOLF.name());
        assertEquals(Team.WEREWOLF, StandardRoles.WEREWOLF.baseTeam());
        assertEquals(List.of(AbilityGrant.unlimited(Ability.MARK),
                        AbilityGrant.unlimited(Ability.VOTE), AbilityGrant.passive(Ability.NIGHT_SPEED)),
                StandardRoles.WEREWOLF.abilities());
    }

    @Test
    void everyStandardRoleStartsWithASpeedOfTwo() {
        assertEquals(2, StandardRoles.DEFAULT_SPEED);
        StandardRoles.ALL.forEach(role -> assertEquals(2, role.defaultSpeed(), role.name()));
    }

    @Test
    void onlyNightSpeedIsPassive() {
        assertFalse(Ability.MARK.passive());
        assertFalse(Ability.VOTE.passive());
        assertTrue(Ability.NIGHT_SPEED.passive());
    }

    @Test
    void listsEveryStandardRole() {
        assertEquals(List.of(StandardRoles.VILLAGER, StandardRoles.WEREWOLF, StandardRoles.IDIOT), StandardRoles.ALL);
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
