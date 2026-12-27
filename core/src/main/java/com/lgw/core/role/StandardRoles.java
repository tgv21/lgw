package com.lgw.core.role;

import com.lgw.core.domain.Team;

import java.util.List;

/**
 * The roles shipped with the core. Every role votes. The werewolf, Warwick, the infect father, the trickster
 * werewolf and the white werewolf are werewolves ({@link AbilityPackage#WEREWOLF}): they also mark at night and move one more time
 * during the night. The assassin, Kira, the white werewolf and the cupid play alone ({@link Team#SOLO}).
 */
public final class StandardRoles {

    /** Every role votes this way: a new vote replaces the previous one of the day. */
    private static final AbilityGrant VOTE = AbilityGrant.unlimited(Ability.VOTE);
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
            List.of(AbilityPackage.WEREWOLF), List.of(VOTE));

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
            List.of(AbilityPackage.WEREWOLF), List.of(AbilityGrant.unlimited(Ability.SPOT_LONERS), VOTE));

    /**
     * Plays alone, and fast. Kills a player on their place during the night, but never two nights in a
     * row; the victim leaves no corpse.
     */
    public static final Role ASSASSIN = new Role("assassin", Team.SOLO, 3,
            List.of(new AbilityGrant(Ability.ASSASSINATE, UsageLimit.everyOtherPhase()), VOTE));

    /** Brings back to life, once a game, a player whose corpse lies on her place. */
    public static final Role WITCH = new Role("witch", Team.VILLAGER, DEFAULT_SPEED,
            List.of(new AbilityGrant(Ability.RESURRECT, UsageLimit.perGame(1)), VOTE));

    /**
     * A villager whose bear growls: when a day starts, the number of werewolves on their place is
     * announced to every player.
     */
    public static final Role BEAR_TAMER = new Role("bear_tamer", Team.VILLAGER, DEFAULT_SPEED,
            List.of(VOTE, AbilityGrant.passive(Ability.GROWL)));

    /**
     * A villager who learns, when each night ends, how many werewolves marked them; once dead, they may
     * shoot a player.
     */
    public static final Role HUNTER = new Role("hunter", Team.VILLAGER, DEFAULT_SPEED,
            List.of(new AbilityGrant(Ability.SHOOT, UsageLimit.perGame(1)), VOTE,
                    AbilityGrant.passive(Ability.SENSE_MARKS)));

    /** A villager who, at night, sees how many players stand on each place, but not who. */
    public static final Role LITTLE_GIRL = new Role("little_girl", Team.VILLAGER, DEFAULT_SPEED,
            List.of(AbilityGrant.unlimited(Ability.COUNT_PLAYERS), VOTE));

    /**
     * Forms a couple during the first night, and wins with it, against everyone else. If the couple dies, the cupid
     * plays for the village; without a couple, alone.
     */
    public static final Role CUPID = new Role("cupid", Team.SOLO, DEFAULT_SPEED,
            List.of(new AbilityGrant(Ability.PAIR, UsageLimit.perGame(1)), VOTE));

    /** Plays alone, and fast. Guesses the role of a player each night: right, the player dies at dawn. */
    public static final Role KIRA = new Role("kira", Team.SOLO, 3,
            List.of(new AbilityGrant(Ability.GUESS, UsageLimit.perPhase(1)), VOTE));

    /** A werewolf who, once a game, turns the victim of the werewolves into a werewolf. */
    public static final Role INFECT_FATHER = new Role("infect_father", Team.WEREWOLF, DEFAULT_SPEED,
            List.of(AbilityPackage.WEREWOLF),
            List.of(new AbilityGrant(Ability.INFECT, UsageLimit.perGame(1)), VOTE));

    /** A werewolf who, each night, sends a player to a random place. */
    public static final Role TRICKSTER_WEREWOLF = new Role("trickster_werewolf", Team.WEREWOLF, DEFAULT_SPEED,
            List.of(AbilityPackage.WEREWOLF),
            List.of(new AbilityGrant(Ability.TELEPORT, UsageLimit.perPhase(1)), VOTE));

    /**
     * Plays alone, but is a werewolf: marks with them and moves one more time at night. Every other night,
     * also devours a player on their place, who dies at dawn.
     */
    public static final Role WHITE_WEREWOLF = new Role("white_werewolf", Team.SOLO, DEFAULT_SPEED,
            List.of(AbilityPackage.WEREWOLF),
            List.of(new AbilityGrant(Ability.DEVOUR, UsageLimit.everyOtherPhase()), VOTE));

    public static final List<Role> ALL = List.of(VILLAGER, WEREWOLF, IDIOT, SEER, CHATTY_SEER, BODYGUARD, WARWICK,
            ASSASSIN, WITCH, BEAR_TAMER, HUNTER, CUPID, KIRA, INFECT_FATHER, TRICKSTER_WEREWOLF,
            WHITE_WEREWOLF, LITTLE_GIRL);

    private StandardRoles() {
    }
}
