package com.lgw.core.game.ability;

import com.lgw.core.domain.PlayerId;

/**
 * What a player aims at when they use an active ability. Every part is optional: each rule checks the
 * parts it needs and ignores the others.
 *
 * @param player       the targeted player, {@code null} if none
 * @param secondPlayer a second targeted player ({@code PAIR}), {@code null} if none
 * @param role         a role name ({@code GUESS}), {@code null} if none
 * @param place        a place of the map ({@code TELEPORT}), {@code null} if none
 */
public record AbilityTarget(PlayerId player, PlayerId secondPlayer, String role, String place) {

    /** No target at all. */
    public static final AbilityTarget NONE = new AbilityTarget(null, null, null, null);

    /**
     * @param player the targeted player, {@code null} if none
     */
    public static AbilityTarget of(PlayerId player) {
        return new AbilityTarget(player, null, null, null);
    }
}
