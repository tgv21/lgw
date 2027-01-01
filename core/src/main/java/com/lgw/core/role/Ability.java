package com.lgw.core.role;

import java.util.Optional;

/**
 * Capabilities a role may grant: their protocol names and descriptions. What each ability does is
 * defined by the game ({@code com.lgw.core.game.ability.AbilityRules}).
 *
 * <p>An active ability is used by the player ({@code USE_ABILITY}); a passive one is applied by the
 * game on its own and cannot be used.
 */
public enum Ability {

    /**
     * Mark a living player on the same place, during the night. At the end of the night, the most
     * marked player dies.
     */
    MARK("Mark a living player standing on the same place as you, during the night. You may mark as many"
            + " players as you like, each once. At the end of the night, the most marked player is killed by the"
            + " werewolves (drawn at random on a tie; nobody if no one is marked).", false),

    /** Vote against a living player during the day; the most voted player is eliminated at its end. */
    VOTE("Vote against another living player during the day. At the end of the day, the most voted player"
            + " is eliminated by the village (the mayor decides on a tie). Voting again replaces your vote. On the"
            + " first day, the vote elects the mayor instead.", false),

    /** See the role of another living player on the same place, during the day. */
    SEE("Learn the role of another living player standing on the same place as you, during the day.", false),

    /** Protect a living player on the same place for the next night, during the day. */
    PROTECT("Protect a living player standing on the same place as you (yourself included), during the day. If"
            + " the werewolves are about to kill that player at the end of the following night, nobody dies. You cannot"
            + " protect the same player two days in a row.", false),

    /** Kill a living player on the same place, during the night: they die at once, without a corpse. */
    ASSASSINATE("Kill a living player standing on the same place as you, during the night: they die at once"
            + " and leave no corpse. Once a night, and never two nights in a row.", false),

    /** Bring back to life the corpse of a player lying on your place. */
    RESURRECT("Bring back to life a player whose corpse lies on your place, at any moment: they stand up"
            + " there, with their role and team. Once a game.", false),

    /** List the places where exactly one player stands, during the night. */
    SPOT_LONERS("List the places where exactly one living player stands, during the night.", false),

    /** Count the living players of every place, during the night. */
    COUNT_PLAYERS("See how many living players stand on each place, during the night, but not who they are.", false),

    /** After your death, kill a living player at once. */
    SHOOT("After your death, kill a living player at once, wherever they stand (they leave a corpse). You may"
            + " shoot until the end of the phase that follows the one of your death. Once a game.", false),

    /** Form a couple of two living players during the first night, and join it. */
    PAIR("During the first night, choose two different living players (yourself included), wherever they"
            + " stand: they become the lovers of a new couple, which you join. Give the second player as"
            + " secondTarget. A player already in a couple cannot be chosen. Once a game.", false),

    /** Guess the role of a living player during the night: they die at dawn if the guess is right. */
    GUESS("During the night, guess the role of another living player, wherever they stand (give the role"
            + " name as role). If you are right, they die when the night ends. Once a night.", false),

    /** Turn the victim of the werewolves of this night into a werewolf instead of killing them. */
    INFECT("During the night: when it ends, the victim of the werewolves is infected instead of killed: they"
            + " join the werewolves. The village learns that someone was infected, but not who. Once a game.",
            false),

    /** Choose a living player on the same place, during the night: they die at dawn. */
    DEVOUR("During the night, choose a living player standing on the same place as you: they die when the"
            + " night ends, with the victim of the werewolves. Once a night, and never two nights in a row.",
            false),

    /** Send every living player of a place to random places, during the night. */
    TELEPORT("During the night, choose a place, wherever it is: every living player standing there, you"
            + " included, is sent to a random other place that is not full. They are told, but not by whom. Once a"
            + " night.", false),

    /** Passive: one more move per phase during the night (speed + 1 at nightfall, - 1 at daybreak). */
    NIGHT_SPEED("Passive: your speed is increased by 1 during the night, so you may move one more time each"
            + " night.", true),

    /** Passive: every role seen with {@link #SEE} is announced to every player (without the target). */
    GOSSIP("Passive: every role you see is announced to every player, without saying whose role it is.",
            true),

    /** Passive: survives the first elimination by the village, but loses the vote and is revealed. */
    VILLAGE_IDIOT("Passive: the first time the village votes you out, you do not die: you are revealed as the"
            + " village idiot and lose your vote. If the village votes you out again, you die.", true),

    /** Passive: when a night ends, learn how many werewolves marked you. */
    SENSE_MARKS("Passive: when a night ends, you learn how many werewolves marked you during it.", true),

    /** Passive: when a day starts, the number of werewolves around you is announced to every player. */
    GROWL("Passive: when a day starts (from day 2), the number of werewolves standing on your place"
            + " (white werewolf, lovers and infected included, even you) is announced to every player.", true);

    private final String description;
    private final boolean passive;

    Ability(String description, boolean passive) {
        this.description = description;
        this.passive = passive;
    }

    public String description() {
        return description;
    }

    /**
     * @return whether the game applies the ability on its own (it cannot be used by the player)
     */
    public boolean passive() {
        return passive;
    }

    /**
     * Resolves an ability from its protocol name (exact, case-sensitive match).
     */
    public static Optional<Ability> fromName(String name) {
        if (name == null) {
            return Optional.empty();
        }
        for (Ability ability : values()) {
            if (ability.name().equals(name)) {
                return Optional.of(ability);
            }
        }
        return Optional.empty();
    }
}
