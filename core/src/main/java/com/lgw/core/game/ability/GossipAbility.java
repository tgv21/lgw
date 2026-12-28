package com.lgw.core.game.ability;

import com.lgw.core.game.Player;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

import java.util.List;

/**
 * {@link Ability#GOSSIP}: every role the owner sees is announced to every player, without the target.
 */
final class GossipAbility implements PassiveAbility {

    @Override
    public Ability ability() {
        return Ability.GOSSIP;
    }

    @Override
    public List<GameUpdate> afterUse(Player owner, GameUpdate update) {
        return update instanceof GameUpdate.RoleSeen seen
                ? List.of(new GameUpdate.RoleAnnounced(seen.role()))
                : List.of();
    }
}
