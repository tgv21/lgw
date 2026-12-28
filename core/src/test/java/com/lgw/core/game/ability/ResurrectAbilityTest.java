package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;
import com.lgw.core.role.StandardRoles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rule of {@link Ability#RESURRECT}, on a {@link FakeContext}.
 */
class ResurrectAbilityTest {

    private static final PlayerId WITCH = PlayerId.of("witch");
    private static final PlayerId DEAD = PlayerId.of("dead");
    private static final PlayerId ALIVE = PlayerId.of("alive");

    private final ActiveAbility rule = AbilityRules.active(Ability.RESURRECT).orElseThrow();
    private FakeContext context;
    private Player witch;
    private Player dead;

    @BeforeEach
    void setUp() {
        context = new FakeContext();
        witch = context.add(new Player(WITCH, StandardRoles.WITCH), "a");
        dead = context.add(new Player(DEAD, StandardRoles.WEREWOLF), "a");
        context.add(new Player(ALIVE, StandardRoles.VILLAGER), "a");
        context.leaveCorpse(dead);
    }

    @Test
    void bringsBackToLifeACorpseOnThePlaceOfTheUser() {
        EventOutcome outcome = rule.use(context, witch, DEAD);

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerRevived(WITCH, DEAD, "a")), outcome);
        assertTrue(dead.isAlive());
        assertEquals(List.of(List.of(WITCH, DEAD)), context.revivals);
    }

    @Test
    void duringTheDayAsDuringTheNight() {
        context.phase = Phase.NIGHT;

        assertTrue(rule.use(context, witch, DEAD).accepted());
    }

    @Test
    void notACorpseOnAnotherPlace() {
        context.positions.put(WITCH, "c");

        assertEquals(EventOutcome.rejected("the corpse of dead is not on your place"), rule.use(context, witch, DEAD));
        assertFalse(dead.isAlive());
    }

    @Test
    void notOnAFullPlace() {
        context.fullPlaces.add("a");

        assertEquals(EventOutcome.rejected("place a is full"), rule.use(context, witch, DEAD));
        assertFalse(dead.isAlive());
    }

    @Test
    void needsADeadPlayerWhoLeftACorpse() {
        assertEquals(EventOutcome.rejected("RESURRECT needs a target"), rule.use(context, witch, (PlayerId) null));
        assertEquals(EventOutcome.rejected("unknown player: ghost"), rule.use(context, witch, PlayerId.of("ghost")));
        assertEquals(EventOutcome.rejected("player alive is alive"), rule.use(context, witch, ALIVE));
        context.corpses.clear();
        assertEquals(EventOutcome.rejected("player dead left no corpse"), rule.use(context, witch, DEAD));
        assertTrue(context.revivals.isEmpty());
    }

    @Test
    void isTheRuleOfResurrect() {
        assertEquals(Ability.RESURRECT, rule.ability());
        assertThrows(NullPointerException.class, () -> rule.use(null, witch, DEAD));
    }
}
