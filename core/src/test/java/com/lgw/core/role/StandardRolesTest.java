package com.lgw.core.role;

import com.lgw.core.domain.Team;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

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
    void theIdiotIsAVillagerWhoSurvivesTheFirstElimination() {
        assertEquals("idiot", StandardRoles.IDIOT.name());
        assertEquals(Team.VILLAGER, StandardRoles.IDIOT.baseTeam());
        assertEquals(2, StandardRoles.IDIOT.defaultSpeed());
        assertEquals(List.of(AbilityGrant.unlimited(Ability.VOTE), AbilityGrant.passive(Ability.VILLAGE_IDIOT)),
                StandardRoles.IDIOT.abilities());
    }

    @Test
    void theSeerSeesOncePerDay() {
        assertEquals("seer", StandardRoles.SEER.name());
        assertEquals(Team.VILLAGER, StandardRoles.SEER.baseTeam());
        assertEquals(2, StandardRoles.SEER.defaultSpeed());
        assertEquals(List.of(new AbilityGrant(Ability.SEE, UsageLimit.perPhase(1)), AbilityGrant.unlimited(Ability.VOTE)),
                StandardRoles.SEER.abilities());
    }

    @Test
    void theChattySeerSeesLikeTheSeerAndGossips() {
        assertEquals("chatty_seer", StandardRoles.CHATTY_SEER.name());
        assertEquals(Team.VILLAGER, StandardRoles.CHATTY_SEER.baseTeam());
        assertEquals(2, StandardRoles.CHATTY_SEER.defaultSpeed());
        assertEquals(List.of(new AbilityGrant(Ability.SEE, UsageLimit.perPhase(1)), AbilityGrant.unlimited(Ability.VOTE),
                AbilityGrant.passive(Ability.GOSSIP)), StandardRoles.CHATTY_SEER.abilities());
    }

    @Test
    void theBodyguardProtectsOncePerDay() {
        assertEquals("bodyguard", StandardRoles.BODYGUARD.name());
        assertEquals(Team.VILLAGER, StandardRoles.BODYGUARD.baseTeam());
        assertEquals(2, StandardRoles.BODYGUARD.defaultSpeed());
        assertEquals(List.of(new AbilityGrant(Ability.PROTECT, UsageLimit.perPhase(1)),
                AbilityGrant.unlimited(Ability.VOTE)), StandardRoles.BODYGUARD.abilities());
    }

    @Test
    void warwickIsAFastWerewolfWhoSpotsLoners() {
        assertEquals("warwick", StandardRoles.WARWICK.name());
        assertEquals(Team.WEREWOLF, StandardRoles.WARWICK.baseTeam());
        assertEquals(3, StandardRoles.WARWICK.defaultSpeed());
        assertEquals(List.of(AbilityGrant.unlimited(Ability.MARK), AbilityGrant.passive(Ability.NIGHT_SPEED),
                AbilityGrant.unlimited(Ability.SPOT_LONERS), AbilityGrant.unlimited(Ability.VOTE)),
                StandardRoles.WARWICK.abilities());
    }

    @Test
    void theAssassinIsAFastSoloKiller() {
        assertEquals("assassin", StandardRoles.ASSASSIN.name());
        assertEquals(Team.SOLO, StandardRoles.ASSASSIN.baseTeam());
        assertEquals(3, StandardRoles.ASSASSIN.defaultSpeed());
        assertEquals(List.of(new AbilityGrant(Ability.ASSASSINATE, UsageLimit.everyOtherPhase()),
                AbilityGrant.unlimited(Ability.VOTE)), StandardRoles.ASSASSIN.abilities());
    }

    @Test
    void theWitchResurrectsOncePerGame() {
        assertEquals("witch", StandardRoles.WITCH.name());
        assertEquals(Team.VILLAGER, StandardRoles.WITCH.baseTeam());
        assertEquals(2, StandardRoles.WITCH.defaultSpeed());
        assertEquals(List.of(new AbilityGrant(Ability.RESURRECT, UsageLimit.perGame(1)),
                AbilityGrant.unlimited(Ability.VOTE)), StandardRoles.WITCH.abilities());
    }

    @Test
    void everyRoleVotesAndEveryWerewolfMarksAndIsFasterAtNight() {
        for (Role role : StandardRoles.ALL) {
            assertTrue(role.has(Ability.VOTE), role.name());
            boolean werewolf = role.baseTeam() == Team.WEREWOLF || role == StandardRoles.WHITE_WEREWOLF;
            assertEquals(werewolf, role.has(Ability.MARK), role.name());
            assertEquals(werewolf, role.has(Ability.NIGHT_SPEED), role.name());
        }
    }

    @Test
    void theBearTamerIsAVillagerWhoseBearGrowls() {
        assertEquals("bear_tamer", StandardRoles.BEAR_TAMER.name());
        assertEquals(Team.VILLAGER, StandardRoles.BEAR_TAMER.baseTeam());
        assertEquals(2, StandardRoles.BEAR_TAMER.defaultSpeed());
        assertEquals(List.of(AbilityGrant.unlimited(Ability.VOTE), AbilityGrant.passive(Ability.GROWL)),
                StandardRoles.BEAR_TAMER.abilities());
    }

    @Test
    void theHunterSensesTheMarksAndShootsOnceAfterDeath() {
        assertEquals("hunter", StandardRoles.HUNTER.name());
        assertEquals(Team.VILLAGER, StandardRoles.HUNTER.baseTeam());
        assertEquals(2, StandardRoles.HUNTER.defaultSpeed());
        assertEquals(List.of(new AbilityGrant(Ability.SHOOT, UsageLimit.perGame(1)), AbilityGrant.unlimited(Ability.VOTE),
                AbilityGrant.passive(Ability.SENSE_MARKS)), StandardRoles.HUNTER.abilities());
    }

    @Test
    void theCupidPairsOnceAGame() {
        assertEquals("cupid", StandardRoles.CUPID.name());
        assertEquals(Team.SOLO, StandardRoles.CUPID.baseTeam());
        assertEquals(2, StandardRoles.CUPID.defaultSpeed());
        assertEquals(List.of(new AbilityGrant(Ability.PAIR, UsageLimit.perGame(1)), AbilityGrant.unlimited(Ability.VOTE)),
                StandardRoles.CUPID.abilities());
    }

    @Test
    void kiraIsAFastSoloPlayerWhoGuessesOnceANight() {
        assertEquals("kira", StandardRoles.KIRA.name());
        assertEquals(Team.SOLO, StandardRoles.KIRA.baseTeam());
        assertEquals(3, StandardRoles.KIRA.defaultSpeed());
        assertEquals(List.of(new AbilityGrant(Ability.GUESS, UsageLimit.perPhase(1)), AbilityGrant.unlimited(Ability.VOTE)),
                StandardRoles.KIRA.abilities());
    }

    @Test
    void theInfectFatherIsAWerewolfWhoInfectsOnceAGame() {
        assertEquals("infect_father", StandardRoles.INFECT_FATHER.name());
        assertEquals(Team.WEREWOLF, StandardRoles.INFECT_FATHER.baseTeam());
        assertEquals(2, StandardRoles.INFECT_FATHER.defaultSpeed());
        assertEquals(List.of(AbilityGrant.unlimited(Ability.MARK), AbilityGrant.passive(Ability.NIGHT_SPEED),
                new AbilityGrant(Ability.INFECT, UsageLimit.perGame(1)), AbilityGrant.unlimited(Ability.VOTE)),
                StandardRoles.INFECT_FATHER.abilities());
    }

    @Test
    void theTricksterWerewolfTeleportsOnceANight() {
        assertEquals("trickster_werewolf", StandardRoles.TRICKSTER_WEREWOLF.name());
        assertEquals(Team.WEREWOLF, StandardRoles.TRICKSTER_WEREWOLF.baseTeam());
        assertEquals(List.of(AbilityGrant.unlimited(Ability.MARK), AbilityGrant.passive(Ability.NIGHT_SPEED),
                new AbilityGrant(Ability.TELEPORT, UsageLimit.perPhase(1)), AbilityGrant.unlimited(Ability.VOTE)),
                StandardRoles.TRICKSTER_WEREWOLF.abilities());
    }

    @Test
    void theWhiteWerewolfPlaysAloneAsAWerewolfAndDevoursEveryOtherNight() {
        assertEquals("white_werewolf", StandardRoles.WHITE_WEREWOLF.name());
        assertEquals(Team.SOLO, StandardRoles.WHITE_WEREWOLF.baseTeam());
        assertEquals(2, StandardRoles.WHITE_WEREWOLF.defaultSpeed());
        assertEquals(List.of(AbilityGrant.unlimited(Ability.MARK), AbilityGrant.passive(Ability.NIGHT_SPEED),
                new AbilityGrant(Ability.DEVOUR, UsageLimit.everyOtherPhase()), AbilityGrant.unlimited(Ability.VOTE)), StandardRoles.WHITE_WEREWOLF.abilities());
    }

    @Test
    void theLittleGirlIsAVillagerWhoCountsPlayers() {
        assertEquals("little_girl", StandardRoles.LITTLE_GIRL.name());
        assertEquals(Team.VILLAGER, StandardRoles.LITTLE_GIRL.baseTeam());
        assertEquals(List.of(AbilityGrant.unlimited(Ability.COUNT_PLAYERS), AbilityGrant.unlimited(Ability.VOTE)),
                StandardRoles.LITTLE_GIRL.abilities());
    }

    @Test
    void theWerewolvesAreTheWerewolfTeamAndTheWhiteWerewolf() {
        assertEquals(Set.of(StandardRoles.WEREWOLF, StandardRoles.WARWICK, StandardRoles.INFECT_FATHER,
                        StandardRoles.TRICKSTER_WEREWOLF, StandardRoles.WHITE_WEREWOLF),
                StandardRoles.ALL.stream().filter(role -> role.packages().contains(AbilityPackage.WEREWOLF))
                        .collect(Collectors.toSet()));
    }

    @Test
    void theWerewolfMarksVotesAndIsFasterAtNight() {
        assertEquals("werewolf", StandardRoles.WEREWOLF.name());
        assertEquals(Team.WEREWOLF, StandardRoles.WEREWOLF.baseTeam());
        assertEquals(List.of(AbilityGrant.unlimited(Ability.MARK), AbilityGrant.passive(Ability.NIGHT_SPEED),
                        AbilityGrant.unlimited(Ability.VOTE)),
                StandardRoles.WEREWOLF.abilities());
    }

    @Test
    void everyStandardRoleButWarwickTheAssassinAndKiraStartsWithASpeedOfTwo() {
        assertEquals(2, StandardRoles.DEFAULT_SPEED);
        StandardRoles.ALL.stream().filter(role -> role != StandardRoles.WARWICK && role != StandardRoles.ASSASSIN
                        && role != StandardRoles.KIRA)
                .forEach(role -> assertEquals(2, role.defaultSpeed(), role.name()));
    }

    @Test
    void onlyTheEffectsAppliedByTheGameArePassive() {
        assertEquals(Set.of(Ability.NIGHT_SPEED, Ability.GOSSIP, Ability.VILLAGE_IDIOT, Ability.SENSE_MARKS,
                        Ability.GROWL),
                Arrays.stream(Ability.values()).filter(Ability::passive)
                        .collect(Collectors.toSet()));
    }

    @Test
    void listsEveryStandardRole() {
        assertEquals(List.of(StandardRoles.VILLAGER, StandardRoles.WEREWOLF, StandardRoles.IDIOT, StandardRoles.SEER,
                StandardRoles.CHATTY_SEER, StandardRoles.BODYGUARD, StandardRoles.WARWICK, StandardRoles.ASSASSIN,
                StandardRoles.WITCH, StandardRoles.BEAR_TAMER, StandardRoles.HUNTER, StandardRoles.CUPID,
                StandardRoles.KIRA, StandardRoles.INFECT_FATHER, StandardRoles.TRICKSTER_WEREWOLF,
                StandardRoles.WHITE_WEREWOLF, StandardRoles.LITTLE_GIRL), StandardRoles.ALL);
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
