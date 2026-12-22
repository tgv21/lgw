package com.lgw.core.role;

import com.lgw.core.domain.Team;

import java.util.List;

/**
 * The roles shipped with the core.
 */
public final class StandardRoles {

    /** Every role able to vote grants it this way: a new vote replaces the previous one of the day. */
    private static final AbilityGrant VOTE = AbilityGrant.unlimited(Ability.VOTE);

    /** Speed of the standard roles at the start of the game: moves allowed per phase. */
    public static final int DEFAULT_SPEED = 2;

    /** No power, but votes. */
    public static final Role VILLAGER = new Role("villager", Team.VILLAGER, DEFAULT_SPEED, List.of(VOTE));

    /**
     * Marks players on their place during the night: the most marked one dies at its end. Moves one
     * more time during the night.
     */
    public static final Role WEREWOLF = new Role("werewolf", Team.WEREWOLF, DEFAULT_SPEED,
            List.of(AbilityGrant.unlimited(Ability.MARK), VOTE, AbilityGrant.passive(Ability.NIGHT_SPEED)));

    /** Plays for the village, but cannot vote. */
    public static final Role IDIOT = new Role("idiot", Team.VILLAGER, DEFAULT_SPEED, List.of());

    public static final List<Role> ALL = List.of(VILLAGER, WEREWOLF, IDIOT);

    private StandardRoles() {
    }
}
