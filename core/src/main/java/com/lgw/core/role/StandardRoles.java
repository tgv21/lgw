package com.lgw.core.role;

import com.lgw.core.domain.Team;

import java.util.List;

/**
 * The roles shipped with the core.
 */
public final class StandardRoles {

    /** Every role able to vote grants it this way: a new vote replaces the previous one of the day. */
    private static final AbilityGrant VOTE = AbilityGrant.unlimited(Ability.VOTE);

    /** No power, but votes. */
    public static final Role VILLAGER = new Role("villager", Team.VILLAGER, List.of(VOTE));

    /** Marks players on their place during the night: the most marked one dies at its end. */
    public static final Role WEREWOLF = new Role("werewolf", Team.WEREWOLF,
            List.of(AbilityGrant.unlimited(Ability.MARK), VOTE));

    /** Plays for the village, but cannot vote. */
    public static final Role IDIOT = new Role("idiot", Team.VILLAGER, List.of());

    public static final List<Role> ALL = List.of(VILLAGER, WEREWOLF, IDIOT);

    private StandardRoles() {
    }
}
