package com.lgw.core.game.event;

/**
 * Why a player died, and whether the death leaves a corpse where the player died.
 */
public enum DeathCause {

    /** Administration command ({@code KILL_PLAYER}). Leaves a corpse. */
    ADMIN(true),

    /** The most marked player at the end of a night ({@link com.lgw.core.role.Ability#MARK}). Leaves a corpse. */
    WEREWOLVES(true),

    /** Eliminated by the vote of the village at the end of a day. Leaves no corpse. */
    VOTE(false),

    /** Killed by an assassin ({@link com.lgw.core.role.Ability#ASSASSINATE}). Leaves no corpse. */
    ASSASSIN(false);

    private final boolean leavesCorpse;

    DeathCause(boolean leavesCorpse) {
        this.leavesCorpse = leavesCorpse;
    }

    /**
     * @return whether the dead player leaves a corpse on the place where they died
     */
    public boolean leavesCorpse() {
        return leavesCorpse;
    }
}
