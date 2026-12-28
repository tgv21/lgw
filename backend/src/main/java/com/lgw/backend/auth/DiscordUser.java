package com.lgw.backend.auth;

import java.util.Map;
import org.springframework.security.oauth2.core.user.OAuth2User;

/**
 * Discord account of the logged-in player, read from {@code GET https://discord.com/api/users/@me}.
 *
 * @param id          Discord snowflake id
 * @param username    unique Discord username
 * @param displayName global display name, or the username if none is set
 * @param avatarUrl   URL of the avatar on the Discord CDN, or {@code null} if none is set
 * @param email       e-mail address, only present with the {@code email} scope
 */
public record DiscordUser(String id, String username, String displayName, String avatarUrl, String email) {

    private static final String CDN = "https://cdn.discordapp.com/avatars/";

    public static DiscordUser from(OAuth2User user) {
        return from(user.getAttributes());
    }

    public static DiscordUser from(Map<String, Object> attributes) {
        String id = string(attributes, "id");
        if (id == null) {
            throw new IllegalArgumentException("Discord user has no id");
        }
        String username = string(attributes, "username");
        String globalName = string(attributes, "global_name");
        String avatar = string(attributes, "avatar");
        String avatarUrl = avatar == null ? null
                : CDN + id + "/" + avatar + (avatar.startsWith("a_") ? ".gif" : ".png");
        return new DiscordUser(id, username, globalName != null ? globalName : username,
                avatarUrl, string(attributes, "email"));
    }

    private static String string(Map<String, Object> attributes, String key) {
        Object value = attributes.get(key);
        return value == null ? null : value.toString();
    }
}
