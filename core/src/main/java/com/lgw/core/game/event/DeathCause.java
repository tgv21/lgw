package com.lgw.core.game.event;

/**
 * Why a player died.
 */
public enum DeathCause {

    /** Administration command ({@code KILL_PLAYER}). */
    ADMIN,

    /** {@link com.lgw.core.role.Ability#NIGHT_KILL} of another player. */
    NIGHT_KILL,

    /** Eliminated by the vote of the village at the end of a day. */
    VOTE
}
