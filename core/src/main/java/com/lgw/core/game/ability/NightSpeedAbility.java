package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.role.Ability;

/**
 * {@link Ability#NIGHT_SPEED}: + 1 speed at nightfall, - 1 at daybreak.
 */
final class NightSpeedAbility implements PassiveAbility {

    @Override
    public Ability ability() {
        return Ability.NIGHT_SPEED;
    }

    @Override
    public void onPhaseStarted(Player owner, Phase phase) {
        owner.changeSpeed(phase == Phase.NIGHT ? 1 : -1);
    }
}
