package com.lgw.core.game.ability;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

import java.util.List;
import java.util.Map;

/**
 * {@link Ability#SENSE_MARKS}: when a night ends, the owner learns how many living werewolves marked them.
 */
final class SenseMarksAbility implements PassiveAbility {

    @Override
    public Ability ability() {
        return Ability.SENSE_MARKS;
    }

    @Override
    public List<GameUpdate> onNightEnded(Player owner, Map<PlayerId, List<PlayerId>> marks) {
        return List.of(new GameUpdate.MarksCounted(owner.id(), marks.getOrDefault(owner.id(), List.of()).size()));
    }
}
