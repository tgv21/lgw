package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.role.Ability;

/**
 * {@link Ability#NIGHT_SPEED}: + 1 speed at nightfall, - 1 at daybreak. The bonus is only removed if it
 * was applied, so a player who gains the ability during a night (infected) is not slowed at daybreak.
 */
final class NightSpeedAbility implements PassiveAbility {

    @Override
    public Ability ability() {
        return Ability.NIGHT_SPEED;
    }

    @Override
    public void onPhaseStarted(Player owner, Phase phase) {
        if (phase == Phase.NIGHT) {
            if (owner.addSpeedBonus(Ability.NIGHT_SPEED)) {
                owner.changeSpeed(1);
            }
        } else if (owner.removeSpeedBonus(Ability.NIGHT_SPEED)) {
            owner.changeSpeed(-1);
        }
    }
}
