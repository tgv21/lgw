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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The checks shared by every {@link PhaseAbility} and {@link TargetedAbility}, on test subclasses.
 */
class TargetedAbilityTest {

    private static final PlayerId USER = PlayerId.of("user");
    private static final PlayerId OTHER = PlayerId.of("other");

    private FakeContext context;
    private Player user;
    private Player other;
    private final List<Player> appliedTo = new ArrayList<>();

    /** Usable during the day on another player; records its targets. */
    private final class Poke extends TargetedAbility {

        private final Optional<String> unavailable;

        Poke(boolean selfAllowed, Optional<String> unavailable) {
            super(Ability.SEE, Phase.DAY, selfAllowed);
            this.unavailable = unavailable;
        }

        @Override
        protected Optional<String> unavailable(AbilityContext ignored) {
            return unavailable;
        }

        @Override
        protected EventOutcome useOn(AbilityContext ignored, Player poker, Player target) {
            appliedTo.add(target);
            return EventOutcome.applied(new GameUpdate.VoteCast(poker.id()));
        }
    }

    @BeforeEach
    void setUp() {
        context = new FakeContext();
        user = context.add(new Player(USER, StandardRoles.SEER), "a");
        other = context.add(new Player(OTHER, StandardRoles.VILLAGER), "b");
    }

    private Poke poke() {
        return new Poke(false, Optional.empty());
    }

    @Test
    void appliesToAValidTarget() {
        assertEquals(EventOutcome.applied(new GameUpdate.VoteCast(USER)), poke().use(context, user, OTHER));
        assertEquals(List.of(other), appliedTo);
    }

    @Test
    void onlyDuringItsPhase() {
        context.phase = Phase.NIGHT;

        assertEquals(EventOutcome.rejected("SEE can only be used during the day"), poke().use(context, user, OTHER));
        assertTrue(appliedTo.isEmpty());
    }

    @Test
    void checksTheExtraConditionAfterThePhase() {
        Poke unavailable = new Poke(false, Optional.of("not today"));

        assertEquals(EventOutcome.rejected("not today"), unavailable.use(context, user, OTHER));
        context.phase = Phase.NIGHT;
        assertEquals(EventOutcome.rejected("SEE can only be used during the day"), unavailable.use(context, user, OTHER));
    }

    @Test
    void needsAnExistingLivingTarget() {
        assertEquals(EventOutcome.rejected("SEE needs a target"), poke().use(context, user, (PlayerId) null));
        assertEquals(EventOutcome.rejected("unknown player: ghost"), poke().use(context, user, PlayerId.of("ghost")));
        other.kill();
        assertEquals(EventOutcome.rejected("player other is already dead"), poke().use(context, user, OTHER));
        assertTrue(appliedTo.isEmpty());
    }

    @Test
    void refusesTheUserUnlessAllowed() {
        assertEquals(EventOutcome.rejected("a player cannot target themselves"), poke().use(context, user, USER));
        assertFalse(poke().selfTargetAllowed());

        Poke selfAllowed = new Poke(true, Optional.empty());
        assertTrue(selfAllowed.selfTargetAllowed());
        assertTrue(selfAllowed.use(context, user, USER).accepted());
        assertEquals(List.of(user), appliedTo);
    }

    @Test
    void knowsItsAbilityAndPhase() {
        assertEquals(Ability.SEE, poke().ability());
        assertEquals(Phase.DAY, poke().phase());
    }

    @Test
    void anActiveRuleCannotImplementAPassiveAbility() {
        assertThrows(IllegalArgumentException.class, () -> new PhaseAbility(Ability.NIGHT_SPEED, Phase.DAY) {
            @Override
            protected EventOutcome useDuringPhase(AbilityContext ignored, Player player, AbilityTarget target) {
                return EventOutcome.rejected("never");
            }
        });
    }

    @Test
    void requiresAnAbilityAndAPhase() {
        assertThrows(NullPointerException.class, () -> new PhaseAbility(null, Phase.DAY) {
            @Override
            protected EventOutcome useDuringPhase(AbilityContext ignored, Player player, AbilityTarget target) {
                return EventOutcome.rejected("never");
            }
        });
        assertThrows(NullPointerException.class, () -> new PhaseAbility(Ability.MARK, null) {
            @Override
            protected EventOutcome useDuringPhase(AbilityContext ignored, Player player, AbilityTarget target) {
                return EventOutcome.rejected("never");
            }
        });
    }
}
