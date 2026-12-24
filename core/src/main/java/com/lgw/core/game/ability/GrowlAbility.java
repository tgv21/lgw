package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.Team;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

import java.util.List;

/**
 * {@link Ability#GROWL}: when a day starts, the number of living players of the {@link Team#WEREWOLF}
 * team on the place of the owner (the owner excluded) is announced to every player. Day 1 starts with the
 * game, before any phase change: the first announcement is on day 2.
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
                            .filter(player -> !player.equals(owner.id()))
                            .flatMap(player -> context.player(player).stream())
                            .filter(player -> player.team() == Team.WEREWOLF)
                            .count();
                    return List.<GameUpdate>of(new GameUpdate.BearGrowled(owner.id(), place, werewolves));
                })
                .orElse(List.of());
    }
}
