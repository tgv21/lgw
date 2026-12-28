package com.lgw.core.game;

import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.role.Ability;
import com.lgw.core.role.AbilityGrant;
import com.lgw.core.role.AbilityPackage;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.role.UsageLimit;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerTest {

    @Test
    void startsAliveInTheBaseTeamOfItsRole() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.WEREWOLF);

        assertEquals(PlayerId.of("p1"), player.id());
        assertEquals(StandardRoles.WEREWOLF, player.role());
        assertEquals(Team.WEREWOLF, player.team());
        assertTrue(player.isAlive());
    }

    @Test
    void canChangeTeamWithoutChangingRole() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);

        player.changeTeam(Team.WEREWOLF);

        assertEquals(Team.WEREWOLF, player.team());
        assertEquals(StandardRoles.VILLAGER, player.role());
        assertEquals(Team.VILLAGER, player.role().baseTeam());
        assertThrows(NullPointerException.class, () -> player.changeTeam(null));
    }

    @Test
    void diesWhenKilled() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);

        player.kill();

        assertFalse(player.isAlive());
        assertTrue(player.toString().contains("dead"));
    }

    @Test
    void cannotBeKilledTwice() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);
        player.kill();

        assertThrows(IllegalStateException.class, player::kill);
    }

    @Test
    void requiresIdAndRole() {
        assertThrows(NullPointerException.class, () -> new Player(null, StandardRoles.VILLAGER));
        assertThrows(NullPointerException.class, () -> new Player(PlayerId.of("p1"), null));
    }

    @Test
    void remembersWhenItUsedEachAbility() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.WEREWOLF);
        GameTime night1 = new GameTime(1, Phase.NIGHT);
        GameTime night2 = new GameTime(2, Phase.NIGHT);
        assertEquals(List.of(), player.usesOf(Ability.MARK));

        player.recordUse(Ability.MARK, night1);
        player.recordUse(Ability.MARK, night2);

        assertEquals(List.of(night1, night2), player.usesOf(Ability.MARK));
        assertThrows(UnsupportedOperationException.class, () -> player.usesOf(Ability.MARK).clear());
        assertThrows(NullPointerException.class, () -> player.recordUse(null, night1));
        assertThrows(NullPointerException.class, () -> player.recordUse(Ability.MARK, null));
        assertThrows(NullPointerException.class, () -> player.usesOf(null));
    }

    @Test
    void startsWithTheDefaultSpeedOfItsRole() {
        Role hare = new Role("hare", Team.VILLAGER, 5, List.of());

        assertEquals(5, new Player(PlayerId.of("p1"), hare).speed());
        assertEquals(2, new Player(PlayerId.of("p2"), StandardRoles.VILLAGER).speed());
    }

    @Test
    void canChangeSpeedWithoutChangingRole() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.WEREWOLF);

        player.changeSpeed(1);
        assertEquals(3, player.speed());
        player.changeSpeed(-3);
        assertEquals(0, player.speed());
        assertEquals(2, player.role().defaultSpeed());
    }

    @Test
    void theSpeedNeverBecomesNegative() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);

        assertThrows(IllegalArgumentException.class, () -> player.changeSpeed(-3));
        assertEquals(2, player.speed());
        assertThrows(ArithmeticException.class, () -> {
            player.changeSpeed(Integer.MAX_VALUE);
        });
        assertEquals(2, player.speed());
    }

    @Test
    void countsItsMovesPerPhase() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);
        GameTime day1 = new GameTime(1, Phase.DAY);
        GameTime night1 = new GameTime(1, Phase.NIGHT);
        assertEquals(0, player.movesDuring(day1));

        player.recordMove(day1);
        player.recordMove(day1);
        player.recordMove(night1);

        assertEquals(2, player.movesDuring(day1));
        assertEquals(1, player.movesDuring(night1));
        assertEquals(0, player.movesDuring(new GameTime(2, Phase.DAY)));
        assertThrows(NullPointerException.class, () -> player.recordMove(null));
        assertThrows(NullPointerException.class, () -> player.movesDuring(null));
    }

    @Test
    void anAbilityMayBeRevoked() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.IDIOT);
        assertTrue(player.hasAbility(Ability.VOTE));
        assertFalse(player.isRevoked(Ability.VOTE));

        player.revoke(Ability.VOTE);

        assertFalse(player.hasAbility(Ability.VOTE));
        assertTrue(player.isRevoked(Ability.VOTE));
        assertTrue(player.role().has(Ability.VOTE), "the role is unchanged");
        assertTrue(player.hasAbility(Ability.VILLAGE_IDIOT));
        assertThrows(NullPointerException.class, () -> player.revoke(null));
        assertThrows(NullPointerException.class, () -> player.isRevoked(null));
    }

    @Test
    void doesNotHaveTheAbilitiesItsRoleLacks() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);

        assertFalse(player.hasAbility(Ability.MARK));
        player.revoke(Ability.MARK);
        assertFalse(player.hasAbility(Ability.MARK));
    }

    @Test
    void showsItsSpeed() {
        assertEquals("Player[p1, villager, VILLAGER, speed 2, alive]",
                new Player(PlayerId.of("p1"), StandardRoles.VILLAGER).toString());
    }

    @Test
    void comesBackToLifeWithItsRoleTeamAndSpeed() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.WEREWOLF);
        player.changeSpeed(1);
        player.kill();

        player.revive();

        assertTrue(player.isAlive());
        assertEquals(StandardRoles.WEREWOLF, player.role());
        assertEquals(Team.WEREWOLF, player.team());
        assertEquals(3, player.speed());
        player.kill();
        assertFalse(player.isAlive(), "may die again");
    }

    @Test
    void aLivingPlayerCannotComeBackToLife() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);

        IllegalStateException error = assertThrows(IllegalStateException.class, player::revive);
        assertEquals("player p1 is alive", error.getMessage());
    }

    @Test
    void isInTheCoupleTeamWhileInACoupleAndKeepsItsOwnTeam() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.WEREWOLF);
        Couple couple = new Couple(1, PlayerId.of("p1"), PlayerId.of("p2"));

        player.enterCouple(couple);

        assertEquals(Team.COUPLE, player.team());
        assertEquals(Team.WEREWOLF, player.ownTeam());
        assertEquals(java.util.Optional.of(couple), player.couple());
        player.changeTeam(Team.VILLAGER);
        assertEquals(Team.COUPLE, player.team(), "the own team changes, not the couple");
        assertEquals(Team.VILLAGER, player.ownTeam());
        player.leaveCouple();
        assertEquals(Team.VILLAGER, player.team());
        assertEquals(java.util.Optional.empty(), player.couple());
    }

    @Test
    void remembersAnInfection() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);

        assertFalse(player.isInfected());
        player.markInfected();
        assertTrue(player.isInfected());
        assertEquals(Team.VILLAGER, player.team(), "the team is changed apart");
    }

    @Test
    void isInOneCoupleAtMost() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);
        player.enterCouple(new Couple(1, PlayerId.of("p1"), PlayerId.of("p2")));

        assertThrows(IllegalStateException.class, () -> player.enterCouple(new Couple(2, PlayerId.of("p1"), PlayerId.of("p3"))));
        assertThrows(NullPointerException.class, () -> player.enterCouple(null));
    }

    @Test
    void joinsACoupleRatherThanChangingToTheCoupleTeam() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);

        assertThrows(IllegalArgumentException.class, () -> player.changeTeam(Team.COUPLE));
        assertEquals(Team.VILLAGER, player.team());
    }

    @Test
    void mayGainAbilitiesItsRoleLacks() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);

        assertTrue(player.gain(com.lgw.core.role.AbilityGrant.unlimited(Ability.MARK)));

        assertTrue(player.hasAbility(Ability.MARK));
        assertEquals(java.util.Optional.of(com.lgw.core.role.AbilityGrant.unlimited(Ability.MARK)), player.grant(Ability.MARK));
        assertEquals(List.of(com.lgw.core.role.AbilityGrant.unlimited(Ability.VOTE),
                com.lgw.core.role.AbilityGrant.unlimited(Ability.MARK)), player.abilities());
        assertFalse(player.gain(com.lgw.core.role.AbilityGrant.unlimited(Ability.VOTE)), "already held through the role");
        assertFalse(player.gain(com.lgw.core.role.AbilityGrant.unlimited(Ability.MARK)), "already gained");
        assertEquals(2, player.abilities().size());
        player.revoke(Ability.MARK);
        assertFalse(player.hasAbility(Ability.MARK));
    }

    @Test
    void whatAPlayerIsDoesNotDependOnTheirTeam() {
        Player white = new Player(PlayerId.of("p1"), StandardRoles.WHITE_WEREWOLF);
        assertTrue(white.is(AbilityPackage.WEREWOLF));
        assertEquals(Team.SOLO, white.team());

        Player villager = new Player(PlayerId.of("p2"), StandardRoles.VILLAGER);
        villager.changeTeam(Team.WEREWOLF);
        villager.gain(AbilityGrant.unlimited(Ability.MARK));
        assertFalse(villager.is(AbilityPackage.WEREWOLF), "neither the team nor a single ability makes a werewolf");
    }

    @Test
    void mayGainAPackage() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);

        assertTrue(player.gain(AbilityPackage.WEREWOLF));

        assertTrue(player.is(AbilityPackage.WEREWOLF));
        assertEquals(Team.VILLAGER, player.team(), "the team is changed apart");
        assertEquals(List.of(AbilityGrant.unlimited(Ability.VOTE), AbilityGrant.unlimited(Ability.MARK),
                AbilityGrant.passive(Ability.NIGHT_SPEED)), player.abilities());
        assertFalse(player.gain(AbilityPackage.WEREWOLF), "already gained");
        assertEquals(3, player.abilities().size());
        assertFalse(new Player(PlayerId.of("p2"), StandardRoles.WEREWOLF).gain(AbilityPackage.WEREWOLF),
                "already through the role");
    }

    @Test
    void gainingAPackageKeepsTheAbilitiesAlreadyHeld() {
        AbilityGrant markOnce = new AbilityGrant(Ability.MARK, UsageLimit.perPhase(1));
        Player player = new Player(PlayerId.of("p1"), new Role("x", Team.VILLAGER, 1, List.of(markOnce)));

        assertTrue(player.gain(AbilityPackage.WEREWOLF));

        assertEquals(List.of(markOnce, AbilityGrant.passive(Ability.NIGHT_SPEED)), player.abilities());
    }

    @Test
    void appliesEachSpeedBonusOnce() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);

        assertFalse(player.removeSpeedBonus(Ability.NIGHT_SPEED), "not applied yet");
        assertTrue(player.addSpeedBonus(Ability.NIGHT_SPEED));
        assertFalse(player.addSpeedBonus(Ability.NIGHT_SPEED));
        assertTrue(player.removeSpeedBonus(Ability.NIGHT_SPEED));
        assertFalse(player.removeSpeedBonus(Ability.NIGHT_SPEED));
    }
}
