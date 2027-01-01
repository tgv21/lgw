package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;
import com.lgw.core.role.StandardRoles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The registry of rules, and the rule of every ability on a {@link FakeContext}.
 */
class AbilityRulesTest {

    private static final PlayerId P1 = PlayerId.of("p1");
    private static final PlayerId P2 = PlayerId.of("p2");
    private static final PlayerId P3 = PlayerId.of("p3");

    @ParameterizedTest
    @EnumSource(Ability.class)
    void everyAbilityHasItsOwnRule(Ability ability) {
        AbilityRule rule = AbilityRules.of(ability);

        assertEquals(ability, rule.ability());
        assertSame(rule, AbilityRules.of(ability), "rules are shared");
        assertEquals(ability.passive(), rule instanceof PassiveAbility);
        assertEquals(ability.passive(), AbilityRules.active(ability).isEmpty());
        assertEquals(!ability.passive(), AbilityRules.passive(ability).isEmpty());
    }

    @Test
    void requiresAnAbility() {
        assertThrows(NullPointerException.class, () -> AbilityRules.of(null));
    }

    @Test
    void eachActiveAbilityHasItsPhaseAndTargetRules() {
        Map<Ability, Phase> phases = Map.of(Ability.MARK, Phase.NIGHT, Ability.VOTE, Phase.DAY, Ability.SEE, Phase.DAY,
                Ability.PROTECT, Phase.DAY, Ability.SPOT_LONERS, Phase.NIGHT,
                Ability.COUNT_PLAYERS, Phase.NIGHT);
        phases.forEach((ability, phase) ->
                assertEquals(phase, ((PhaseAbility) AbilityRules.of(ability)).phase(), ability.name()));
        Set<Ability> targeted = Set.of(Ability.MARK, Ability.VOTE, Ability.SEE, Ability.PROTECT);
        phases.keySet().forEach(ability ->
                assertEquals(targeted.contains(ability), AbilityRules.of(ability) instanceof TargetedAbility));
        assertTrue(((TargetedAbility) AbilityRules.of(Ability.PROTECT)).selfTargetAllowed());
        for (Ability ability : List.of(Ability.MARK, Ability.VOTE, Ability.SEE)) {
            assertFalse(((TargetedAbility) AbilityRules.of(ability)).selfTargetAllowed(), ability.name());
        }
    }

    private static EventOutcome use(Ability ability, FakeContext context, Player user, PlayerId target) {
        return AbilityRules.active(ability).orElseThrow().use(context, user, target);
    }

    @Test
    void seeRevealsTheRoleOfTheTarget() {
        FakeContext context = new FakeContext();
        Player seer = context.add(new Player(P1, StandardRoles.SEER), "a");
        context.add(new Player(P2, StandardRoles.WARWICK), "a");

        assertEquals(EventOutcome.applied(new GameUpdate.RoleSeen(P1, P2, "warwick")),
                use(Ability.SEE, context, seer, P2));
    }

    @Test
    void protectRecordsTheProtection() {
        FakeContext context = new FakeContext();
        Player bodyguard = context.add(new Player(P1, StandardRoles.BODYGUARD), "a");
        context.add(new Player(P2, StandardRoles.VILLAGER), "a");

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerProtected(P1, P2)),
                use(Ability.PROTECT, context, bodyguard, P2));
        assertEquals(Map.of(P1, P2), context.protections);
        assertTrue(use(Ability.PROTECT, context, bodyguard, P1).accepted());
        assertEquals(Map.of(P1, P1), context.protections, "a new protection replaces the previous one");
    }

    @Test
    void protectRefusesThePlayerProtectedTheDayBefore() {
        FakeContext context = new FakeContext();
        Player bodyguard = context.add(new Player(P1, StandardRoles.BODYGUARD), "a");
        context.add(new Player(P2, StandardRoles.VILLAGER), "a");
        context.protectedTheDayBefore.put(P1, P2);

        assertEquals(EventOutcome.rejected("player p2 cannot be protected two days in a row"),
                use(Ability.PROTECT, context, bodyguard, P2));
        assertEquals(Map.of(), context.protections);
        assertTrue(use(Ability.PROTECT, context, bodyguard, P1).accepted());
    }

    @Test
    void seeAndProtectOnlyReachThePlaceOfTheUser() {
        FakeContext context = new FakeContext();
        Player seer = context.add(new Player(P1, StandardRoles.SEER), "a");
        context.add(new Player(P2, StandardRoles.VILLAGER), "b");

        EventOutcome elsewhere = EventOutcome.rejected("player p2 is not on the same place");
        assertEquals(elsewhere, use(Ability.SEE, context, seer, P2));
        assertEquals(elsewhere, use(Ability.PROTECT, context, seer, P2));
        assertEquals(Map.of(), context.protections);
    }

    @Test
    void teleportSendsThePlayersOfThePlaceElsewhere() {
        FakeContext context = new FakeContext();
        context.phase = Phase.NIGHT;
        context.places.addAll(List.of("a", "b"));
        Player trickster = context.add(new Player(P1, StandardRoles.TRICKSTER_WEREWOLF), "a");
        context.add(new Player(P2, StandardRoles.VILLAGER), "a");

        TeleportAbility teleport = new TeleportAbility();
        assertEquals(EventOutcome.applied(new GameUpdate.PlayerTeleported(P1, P1, "a", "b"),
                        new GameUpdate.PlayerTeleported(P1, P2, "a", "b"), new GameUpdate.PlaceScattered(P1, "a")),
                teleport.use(context, trickster, new AbilityTarget(null, null, null, "a")));
        context.fullPlaces.add("a");
        assertEquals(EventOutcome.rejected("every other place is full"),
                teleport.use(context, trickster, new AbilityTarget(null, null, null, "b")));
    }

    @Test
    void voteRecordsTheBallotFromTheFirstDay() {
        FakeContext context = new FakeContext();
        Player voter = context.add(new Player(P1, StandardRoles.VILLAGER), "a");
        context.add(new Player(P2, StandardRoles.WEREWOLF), "b");

        assertEquals(EventOutcome.applied(new GameUpdate.VoteCast(P1)), use(Ability.VOTE, context, voter, P2));
        assertEquals(Map.of(P1, P2), context.votes);

        context.day = 1;
        assertEquals(EventOutcome.applied(new GameUpdate.VoteCast(P1)), use(Ability.VOTE, context, voter, P2));
    }

    @Test
    void markNeedsTheSamePlaceAndOnlyOnce() {
        FakeContext context = new FakeContext();
        context.phase = Phase.NIGHT;
        Player werewolf = context.add(new Player(P1, StandardRoles.WEREWOLF), "a");
        context.add(new Player(P2, StandardRoles.VILLAGER), "a");
        context.add(new Player(P3, StandardRoles.VILLAGER), "b");

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerMarked(P1, P2)), use(Ability.MARK, context, werewolf, P2));
        assertEquals(EventOutcome.rejected("player p2 is already marked by p1"), use(Ability.MARK, context, werewolf, P2));
        assertEquals(EventOutcome.rejected("player p3 is not on the same place"),
                use(Ability.MARK, context, werewolf, P3));
    }

    @Test
    void spotLonersListsThePlacesWithASinglePlayer() {
        FakeContext context = new FakeContext();
        context.phase = Phase.NIGHT;
        Player warwick = context.add(new Player(P1, StandardRoles.WARWICK), "a");
        context.add(new Player(P2, StandardRoles.VILLAGER), "b");
        context.add(new Player(P3, StandardRoles.VILLAGER), "b");
        context.add(new Player(PlayerId.of("p4"), StandardRoles.VILLAGER), "c");

        assertEquals(EventOutcome.applied(new GameUpdate.LonersSpotted(P1, List.of("a", "c"))),
                use(Ability.SPOT_LONERS, context, warwick, null));
        assertTrue(use(Ability.SPOT_LONERS, context, warwick, P2).accepted(), "a target is ignored");
        context.phase = Phase.DAY;
        assertEquals(EventOutcome.rejected("SPOT_LONERS can only be used during the night"),
                use(Ability.SPOT_LONERS, context, warwick, null));
    }

    @Test
    void nightSpeedFollowsThePhases() {
        Player werewolf = new Player(P1, StandardRoles.WEREWOLF);
        PassiveAbility nightSpeed = AbilityRules.passive(Ability.NIGHT_SPEED).orElseThrow();

        nightSpeed.onPhaseStarted(werewolf, Phase.NIGHT);
        assertEquals(3, werewolf.speed());
        nightSpeed.onPhaseStarted(werewolf, Phase.DAY);
        assertEquals(2, werewolf.speed());
    }

    @Test
    void gossipAnnouncesOnlyTheSeenRoles() {
        Player seer = new Player(P1, StandardRoles.CHATTY_SEER);
        PassiveAbility gossip = AbilityRules.passive(Ability.GOSSIP).orElseThrow();

        assertEquals(List.of(new GameUpdate.RoleAnnounced("werewolf")),
                gossip.afterUse(seer, new GameUpdate.RoleSeen(P1, P2, "werewolf")));
        assertEquals(List.of(), gossip.afterUse(seer, new GameUpdate.VoteCast(P1)));
    }

    @Test
    void theVillageIdiotSurvivesOnceThenLosesTheVote() {
        Player idiot = new Player(P1, StandardRoles.IDIOT);
        PassiveAbility villageIdiot = AbilityRules.passive(Ability.VILLAGE_IDIOT).orElseThrow();

        assertEquals(Optional.of(List.of(new GameUpdate.IdiotRevealed(P1))), villageIdiot.onVotedOut(idiot));
        assertFalse(idiot.hasAbility(Ability.VOTE));
        assertFalse(idiot.hasAbility(Ability.VILLAGE_IDIOT));
        assertTrue(idiot.isAlive());
    }

    @Test
    void passiveHooksDoNothingByDefault() {
        PassiveAbility idle = () -> Ability.GOSSIP;
        Player player = new Player(P1, StandardRoles.VILLAGER);

        idle.onPhaseStarted(player, Phase.NIGHT);
        assertEquals(2, player.speed());
        assertEquals(List.of(), idle.afterUse(player, new GameUpdate.RoleSeen(P1, P2, "seer")));
        assertEquals(Optional.empty(), idle.onVotedOut(player));
        assertInstanceOf(AbilityRule.class, idle);
    }
}
