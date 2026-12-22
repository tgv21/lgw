package com.lgw.core.role;

import com.lgw.core.domain.Team;

import java.util.List;

/**
 * The roles shipped with the core. Every role votes; the werewolves (werewolf, Warwick) also mark at
 * night and move one more time during the night. The assassin plays alone ({@link Team#SOLO}).
 */
public final class StandardRoles {

    /** Every role votes this way: a new vote replaces the previous one of the day. */
    private static final AbilityGrant VOTE = AbilityGrant.unlimited(Ability.VOTE);
    private static final AbilityGrant MARK = AbilityGrant.unlimited(Ability.MARK);
    private static final AbilityGrant NIGHT_SPEED = AbilityGrant.passive(Ability.NIGHT_SPEED);
    /** The seers see one player each day. */
    private static final AbilityGrant SEE = new AbilityGrant(Ability.SEE, UsageLimit.perPhase(1));

    /** Speed of most standard roles at the start of the game: moves allowed per phase. */
    public static final int DEFAULT_SPEED = 2;

    /** No power, but votes. */
    public static final Role VILLAGER = new Role("villager", Team.VILLAGER, DEFAULT_SPEED, List.of(VOTE));

    /**
     * Marks players on their place during the night: the most marked one dies at its end. Moves one
     * more time during the night.
     */
    public static final Role WEREWOLF = new Role("werewolf", Team.WEREWOLF, DEFAULT_SPEED,
            List.of(MARK, VOTE, NIGHT_SPEED));

    /** A villager who survives the first elimination by the village, but then loses the vote. */
    public static final Role IDIOT = new Role("idiot", Team.VILLAGER, DEFAULT_SPEED,
            List.of(VOTE, AbilityGrant.passive(Ability.VILLAGE_IDIOT)));

    /** Sees the role of one player each day. */
    public static final Role SEER = new Role("seer", Team.VILLAGER, DEFAULT_SPEED, List.of(SEE, VOTE));

    /** Sees the role of one player each day, and that role is announced to every player. */
    public static final Role CHATTY_SEER = new Role("chatty_seer", Team.VILLAGER, DEFAULT_SPEED,
            List.of(SEE, VOTE, AbilityGrant.passive(Ability.GOSSIP)));

    /** Protects one player each day from the werewolves of the following night. */
    public static final Role BODYGUARD = new Role("bodyguard", Team.VILLAGER, DEFAULT_SPEED,
            List.of(new AbilityGrant(Ability.PROTECT, UsageLimit.perPhase(1)), VOTE));

    /** A fast werewolf who, at night, can list the places where a single player stands. */
    public static final Role WARWICK = new Role("warwick", Team.WEREWOLF, 3,
            List.of(MARK, AbilityGrant.unlimited(Ability.SPOT_LONERS), VOTE, NIGHT_SPEED));

    /**
     * Plays alone, and fast. Kills a player on their place during the night, but never two nights in a
     * row; the victim leaves no corpse.
     */
    public static final Role ASSASSIN = new Role("assassin", Team.SOLO, 3,
            List.of(new AbilityGrant(Ability.ASSASSINATE, UsageLimit.everyOtherPhase()), VOTE));

    /** Brings back to life, once a game, a player whose corpse lies on her place. */
    public static final Role WITCH = new Role("witch", Team.VILLAGER, DEFAULT_SPEED,
            List.of(new AbilityGrant(Ability.RESURRECT, UsageLimit.perGame(1)), VOTE));

    public static final List<Role> ALL = List.of(VILLAGER, WEREWOLF, IDIOT, SEER, CHATTY_SEER, BODYGUARD, WARWICK,
            ASSASSIN, WITCH);

    private StandardRoles() {
    }
}
