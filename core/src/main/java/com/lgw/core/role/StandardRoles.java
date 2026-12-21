package com.lgw.core.role;

import com.lgw.core.domain.Team;

import java.util.List;

/**
 * The roles shipped with the core.
 */
public final class StandardRoles {

    /** No ability. */
    public static final Role VILLAGER = new Role("villager", Team.VILLAGER, List.of());

    /**
     * May kill a player on the same place during the night, once per night ({@link Ability#NIGHT_KILL}
     * is a night-only ability, so one use per phase is one use per night).
     */
    public static final Role WEREWOLF = new Role("werewolf", Team.WEREWOLF,
            List.of(new AbilityGrant(Ability.NIGHT_KILL, UsageLimit.perPhase(1))));

    public static final List<Role> ALL = List.of(VILLAGER, WEREWOLF);

    private StandardRoles() {
    }
}
