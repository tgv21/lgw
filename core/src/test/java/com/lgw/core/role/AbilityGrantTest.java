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
    void passiveGrantIsUnlimited() {
        assertEquals(new AbilityGrant(Ability.NIGHT_SPEED, UsageLimit.unlimited()),
                AbilityGrant.passive(Ability.NIGHT_SPEED));
    }

    @Test
    void onlyAPassiveAbilityMayBeGrantedAsPassive() {
        assertThrows(IllegalArgumentException.class, () -> AbilityGrant.passive(Ability.MARK));
        assertThrows(IllegalArgumentException.class, () -> AbilityGrant.passive(Ability.VOTE));
    }

    @Test
    void aPassiveAbilityCannotBeLimited() {
        assertThrows(IllegalArgumentException.class,
                () -> new AbilityGrant(Ability.NIGHT_SPEED, UsageLimit.perPhase(1)));
        assertThrows(IllegalArgumentException.class,
                () -> new AbilityGrant(Ability.NIGHT_SPEED, UsageLimit.perGame(3)));
    }

    @Test
    void requiresAnAbilityAndALimit() {
        assertThrows(NullPointerException.class, () -> new AbilityGrant(null, UsageLimit.unlimited()));
        assertThrows(NullPointerException.class, () -> new AbilityGrant(Ability.MARK, null));
    }
}
