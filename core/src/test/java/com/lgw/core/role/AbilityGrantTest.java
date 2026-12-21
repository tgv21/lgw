package com.lgw.core.role;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AbilityGrantTest {

    @Test
    void keepsItsAbilityAndLimit() {
        AbilityGrant grant = new AbilityGrant(Ability.MARK, UsageLimit.perPhase(1));

        assertEquals(Ability.MARK, grant.ability());
        assertEquals(UsageLimit.perPhase(1), grant.limit());
    }

    @Test
    void unlimitedGrant() {
        assertEquals(new AbilityGrant(Ability.MARK, UsageLimit.unlimited()),
                AbilityGrant.unlimited(Ability.MARK));
    }

    @Test
    void requiresAnAbilityAndALimit() {
        assertThrows(NullPointerException.class, () -> new AbilityGrant(null, UsageLimit.unlimited()));
        assertThrows(NullPointerException.class, () -> new AbilityGrant(Ability.MARK, null));
    }
}
