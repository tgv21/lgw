package com.lgw.core.game.ability;

import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;
import com.lgw.core.role.AbilityPackage;
import com.lgw.core.role.StandardRoles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rules of the abilities of the bear tamer, the hunter, the cupid, Kira, the infect father and the
 * white werewolf, on a {@link FakeContext}.
 */
class NewRoleAbilitiesTest {

    private static final PlayerId P1 = PlayerId.of("p1");
    private static final PlayerId P2 = PlayerId.of("p2");
    private static final PlayerId P3 = PlayerId.of("p3");

    private final FakeContext context = new FakeContext();

    @BeforeEach
    void setUp() {
        context.phase = Phase.NIGHT;
        context.day = 1;
    }

    private static ActiveAbility rule(Ability ability) {
        return AbilityRules.active(ability).orElseThrow();
    }

    private static PassiveAbility passive(Ability ability) {
        return AbilityRules.passive(ability).orElseThrow();
    }

    @Test
    void onlyTheShotIsUsableWhenDead() {
        for (Ability ability : Ability.values()) {
            AbilityRules.active(ability).ifPresent(rule ->
                    assertEquals(ability == Ability.SHOOT, rule.usableWhenDead(), ability.name()));
        }
    }

    @Test
    void theNewAbilitiesHaveTheirPhaseAndTargetRules() {
        assertEquals(Phase.NIGHT, ((PhaseAbility) rule(Ability.PAIR)).phase());
        assertEquals(Phase.NIGHT, ((PhaseAbility) rule(Ability.GUESS)).phase());
        assertEquals(Phase.NIGHT, ((PhaseAbility) rule(Ability.INFECT)).phase());
        assertFalse(((TargetedAbility) rule(Ability.DEVOUR)).selfTargetAllowed());
        assertEquals(Phase.NIGHT, ((PhaseAbility) rule(Ability.DEVOUR)).phase());
        assertFalse(rule(Ability.SHOOT) instanceof PhaseAbility, "any phase");
    }

    @Test
    void theShotKillsALivingPlayerAfterTheDeathOfTheUser() {
        Player hunter = context.add(new Player(P1, StandardRoles.HUNTER), "a");
        context.add(new Player(P2, StandardRoles.WEREWOLF), "c");
        context.leaveCorpse(hunter);
        context.deathTimes.put(P1, new GameTime(1, Phase.DAY));

        EventOutcome outcome = rule(Ability.SHOOT).use(context, hunter, P2);

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerKilled(P2, P1, DeathCause.HUNTER)), outcome);
        assertEquals(List.of(List.of(P1, P2, DeathCause.HUNTER)), context.kills);
    }

    @Test
    void theShotNeedsTheDeathOfTheUserAndHasATimeLimit() {
        Player hunter = context.add(new Player(P1, StandardRoles.HUNTER), "a");
        context.add(new Player(P2, StandardRoles.WEREWOLF), "a");

        assertEquals(EventOutcome.rejected("SHOOT can only be used after your death"), rule(Ability.SHOOT).use(context, hunter, P2));
        hunter.kill();
        assertEquals(EventOutcome.rejected("SHOOT can only be used until the end of the phase after your death"),
                rule(Ability.SHOOT).use(context, hunter, P2), "no known death");
        context.deathTimes.put(P1, new GameTime(1, Phase.DAY));
        context.phase = Phase.DAY;
        context.day = 2;
        assertEquals(EventOutcome.rejected("SHOOT can only be used until the end of the phase after your death"),
                rule(Ability.SHOOT).use(context, hunter, P2));
        assertThrows(NullPointerException.class, () -> rule(Ability.SHOOT).use(null, hunter, P2));
    }

    @Test
    void thePairingFormsACoupleThroughTheContext() {
        Player cupid = context.add(new Player(P1, StandardRoles.CUPID), "a");
        context.add(new Player(P2, StandardRoles.VILLAGER), "a");
        context.add(new Player(P3, StandardRoles.WEREWOLF), "c");

        EventOutcome outcome = rule(Ability.PAIR).use(context, cupid, new AbilityTarget(P2, P3, null, null));

        assertEquals(EventOutcome.applied(new GameUpdate.CoupleFormed(1, P2, P3)), outcome);
        assertEquals(List.of(List.of(P1, P2, P3)), context.couples);
    }

    @Test
    void thePairingIsOnlyOnTheFirstNight() {
        Player cupid = context.add(new Player(P1, StandardRoles.CUPID), "a");
        context.add(new Player(P2, StandardRoles.VILLAGER), "a");
        context.day = 2;

        assertEquals(EventOutcome.rejected("PAIR can only be used during the first night"),
                rule(Ability.PAIR).use(context, cupid, new AbilityTarget(P1, P2, null, null)));
        assertEquals(List.of(), context.couples);
    }

    @Test
    void aRightGuessSchedulesADeathAtDawnAndAWrongOneDoesNot() {
        Player kira = context.add(new Player(P1, StandardRoles.KIRA), "a");
        context.add(new Player(P2, StandardRoles.SEER), "c");

        assertEquals(EventOutcome.applied(new GameUpdate.RoleGuessed(P1, P2, "villager")),
                rule(Ability.GUESS).use(context, kira, new AbilityTarget(P2, null, "villager", null)));
        assertEquals(List.of(), context.dawnKills);
        assertEquals(EventOutcome.applied(new GameUpdate.RoleGuessed(P1, P2, "seer")),
                rule(Ability.GUESS).use(context, kira, new AbilityTarget(P2, null, "seer", null)));
        assertEquals(List.of(List.of(P1, P2, DeathCause.KIRA)), context.dawnKills);
    }

    @Test
    void theInfectionIsArmedWithoutTarget() {
        Player father = context.add(new Player(P1, StandardRoles.INFECT_FATHER), "a");

        assertEquals(EventOutcome.applied(new GameUpdate.InfectionArmed(P1)),
                rule(Ability.INFECT).use(context, father, AbilityTarget.NONE));
        assertEquals(List.of(P1), context.infectors);
    }

    @Test
    void theDevouringSchedulesADeathAtDawnOnTheSamePlace() {
        Player white = context.add(new Player(P1, StandardRoles.WHITE_WEREWOLF), "a");
        context.add(new Player(P2, StandardRoles.VILLAGER), "a");
        context.add(new Player(P3, StandardRoles.VILLAGER), "c");

        assertEquals(EventOutcome.rejected("player p3 is not on the same place"), rule(Ability.DEVOUR).use(context, white, P3));
        assertEquals(EventOutcome.applied(new GameUpdate.PreyChosen(P1, P2)), rule(Ability.DEVOUR).use(context, white, P2));
        assertEquals(List.of(List.of(P1, P2, DeathCause.WHITE_WEREWOLF)), context.dawnKills);
    }

    @Test
    void theMarksAreCountedForTheOwner() {
        Player hunter = new Player(P1, StandardRoles.HUNTER);

        assertEquals(List.of(new GameUpdate.MarksCounted(P1, 2)),
                passive(Ability.SENSE_MARKS).onNightEnded(hunter, Map.of(P1, List.of(P2, P3), P2, List.of(P3))));
        assertEquals(List.of(new GameUpdate.MarksCounted(P1, 0)),
                passive(Ability.SENSE_MARKS).onNightEnded(hunter, Map.of(P2, List.of(P3))));
    }

    @Test
    void theBearCountsTheWerewolvesOnThePlaceOfItsTamerAtDaybreak() {
        Player tamer = context.add(new Player(P1, StandardRoles.BEAR_TAMER), "a");
        context.add(new Player(P2, StandardRoles.WEREWOLF), "a");
        context.add(new Player(P3, StandardRoles.WEREWOLF), "c");
        context.add(new Player(PlayerId.of("p4"), StandardRoles.WHITE_WEREWOLF), "a");
        Player turned = context.add(new Player(PlayerId.of("p5"), StandardRoles.VILLAGER), "a");
        turned.gain(AbilityPackage.WEREWOLF);
        Player traitor = context.add(new Player(PlayerId.of("p6"), StandardRoles.VILLAGER), "a");
        traitor.changeTeam(Team.WEREWOLF);

        assertEquals(List.of(new GameUpdate.BearGrowled(P1, "a", 3)),
                passive(Ability.GROWL).afterPhaseStarted(tamer, Phase.DAY, context));
        assertEquals(List.of(), passive(Ability.GROWL).afterPhaseStarted(tamer, Phase.NIGHT, context));

        tamer.gain(AbilityPackage.WEREWOLF);
        assertEquals(List.of(new GameUpdate.BearGrowled(P1, "a", 4)),
                passive(Ability.GROWL).afterPhaseStarted(tamer, Phase.DAY, context), "the tamer counts too");
    }

    @Test
    void theNightSpeedIsOnlyRemovedIfItWasGiven() {
        Player gained = new Player(P1, StandardRoles.VILLAGER);

        passive(Ability.NIGHT_SPEED).onPhaseStarted(gained, Phase.DAY);
        assertEquals(2, gained.speed(), "no bonus to remove");
        passive(Ability.NIGHT_SPEED).onPhaseStarted(gained, Phase.NIGHT);
        passive(Ability.NIGHT_SPEED).onPhaseStarted(gained, Phase.NIGHT);
        assertEquals(3, gained.speed(), "the bonus is given once");
        passive(Ability.NIGHT_SPEED).onPhaseStarted(gained, Phase.DAY);
        assertEquals(2, gained.speed());
    }

    @Test
    void thePassiveHooksDoNothingByDefault() {
        Player player = new Player(P1, StandardRoles.VILLAGER);
        PassiveAbility gossip = passive(Ability.GOSSIP);

        assertEquals(List.of(), gossip.afterPhaseStarted(player, Phase.DAY, context));
        assertEquals(List.of(), gossip.onNightEnded(player, Map.of(P1, List.of(P2))));
        assertTrue(passive(Ability.GROWL).onVotedOut(player).isEmpty());
    }
}
