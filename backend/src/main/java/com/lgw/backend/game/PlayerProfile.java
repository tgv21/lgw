package com.lgw.backend.game;

/**
 * How a player is shown in a game.
 *
 * @param name      display name (Discord display name)
 * @param avatarUrl Discord avatar, or {@code null}: the frontend shows the initials
 */
public record PlayerProfile(String name, String avatarUrl) {
}
