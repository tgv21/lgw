package com.lgw.core.game.ability;

import com.lgw.core.game.Player;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

import java.util.List;
import java.util.Optional;

/**
 * {@link Ability#VILLAGE_IDIOT}: the first time the village votes the owner out, they survive, are
 * revealed and lose the vote. The ability is then revoked, so a second elimination kills them.
 */
final class VillageIdiotAbility implements PassiveAbility {

    @Override
    public Ability ability() {
        return Ability.VILLAGE_IDIOT;
    }

    @Override
    public Optional<List<GameUpdate>> onVotedOut(Player owner) {
        owner.revoke(Ability.VOTE);
        owner.revoke(Ability.VILLAGE_IDIOT);
        return Optional.of(List.of(new GameUpdate.IdiotRevealed(owner.id())));
    }
}
