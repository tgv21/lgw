package com.lgw.core.game.event;

/**
 * Why a player died.
 */
public enum DeathCause {

    /** Administration command ({@code KILL_PLAYER}). */
    ADMIN,

    /** The most marked player at the end of a night ({@link com.lgw.core.role.Ability#MARK}). */
    WEREWOLVES,

    /** Eliminated by the vote of the village at the end of a day. */
    VOTE
}
