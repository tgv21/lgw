package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

import java.util.Optional;

/**
 * {@link Ability#DEVOUR}: during the night, chooses another living player on the same place, who dies
 * when the night ends ({@link DeathCause#WHITE_WEREWOLF}), with the victim of the werewolves, if both are
 * still alive then. A bodyguard does not protect from it. How often it may be used is up to the role
 * (the white werewolf: once a night, never two nights in a row).
 */
final class DevourAbility extends TargetedAbility {

    DevourAbility() {
        super(Ability.DEVOUR, Phase.NIGHT, false);
    }

    @Override
    protected EventOutcome useOn(AbilityContext context, Player hunter, Player prey) {
        Optional<String> elsewhere = notOnSamePlace(context, hunter, prey);
        if (elsewhere.isPresent()) {
            return EventOutcome.rejected(elsewhere.get());
        }
        context.scheduleDawnKill(hunter.id(), prey.id(), DeathCause.WHITE_WEREWOLF);
        return EventOutcome.applied(new GameUpdate.PreyChosen(hunter.id(), prey.id()));
    }
}
