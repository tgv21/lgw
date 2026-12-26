package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

import java.util.List;

/**
 * {@link Ability#GROWL}: when a day starts, the number of living werewolves on the place of the owner is
 * announced to every player. A werewolf is whoever marks with the pack ({@link Ability#MARK}), whatever their
 * team: the white werewolf, a werewolf in a couple and an infected player count, the owner too once infected.
 * Day 1 starts with the game, before any phase change: the first announcement is on day 2.
 */
final class GrowlAbility implements PassiveAbility {

    @Override
    public Ability ability() {
        return Ability.GROWL;
    }

    @Override
    public List<GameUpdate> afterPhaseStarted(Player owner, Phase phase, AbilityContext context) {
        if (phase != Phase.DAY) {
            return List.of();
        }
        return context.positionOf(owner.id())
                .map(place -> {
                    int werewolves = (int) context.playersOn(place).stream()
                            .flatMap(player -> context.player(player).stream())
                            .filter(player -> player.hasAbility(Ability.MARK))
                            .count();
                    return List.<GameUpdate>of(new GameUpdate.BearGrowled(owner.id(), place, werewolves));
                })
                .orElse(List.of());
    }
}
