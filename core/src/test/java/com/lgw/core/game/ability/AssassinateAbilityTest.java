package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;
import com.lgw.core.role.StandardRoles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rule of {@link Ability#ASSASSINATE}, on a {@link FakeContext}.
 */
class AssassinateAbilityTest {

    private static final PlayerId ASSASSIN = PlayerId.of("assassin");
    private static final PlayerId NEAR = PlayerId.of("near");
    private static final PlayerId FAR = PlayerId.of("far");

    private final ActiveAbility rule = AbilityRules.active(Ability.ASSASSINATE).orElseThrow();
    private FakeContext context;
    private Player assassin;

    @BeforeEach
    void setUp() {
        context = new FakeContext();
        context.phase = Phase.NIGHT;
        assassin = context.add(new Player(ASSASSIN, StandardRoles.ASSASSIN), "a");
        context.add(new Player(NEAR, StandardRoles.VILLAGER), "a");
        context.add(new Player(FAR, StandardRoles.VILLAGER), "c");
    }

    @Test
    void killsAPlayerOnTheSamePlaceAtOnceWithoutACorpse() {
        EventOutcome outcome = rule.use(context, assassin, NEAR);

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerKilled(NEAR, ASSASSIN, DeathCause.ASSASSIN)), outcome);
        assertEquals(List.of(List.of(ASSASSIN, NEAR, DeathCause.ASSASSIN)), context.kills);
        assertFalse(DeathCause.ASSASSIN.leavesCorpse());
    }

    @Test
    void notAPlayerOnAnotherPlace() {
        assertEquals(EventOutcome.rejected("player far is not on the same place"), rule.use(context, assassin, FAR));
        assertTrue(context.kills.isEmpty());
    }

    @Test
    void onlyDuringTheNightAndNotOnThemselves() {
        assertEquals(EventOutcome.rejected("a player cannot target themselves"), rule.use(context, assassin, ASSASSIN));
        context.phase = Phase.DAY;
        assertEquals(EventOutcome.rejected("ASSASSINATE can only be used during the night"),
                rule.use(context, assassin, NEAR));
        assertTrue(context.kills.isEmpty());
    }
}
