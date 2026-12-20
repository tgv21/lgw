package com.lgw.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DiscordUserTest {

    private static Map<String, Object> attributes() {
        Map<String, Object> attributes = new HashMap<>();
        attributes.put("id", "80351110224678912");
        attributes.put("username", "nelly");
        attributes.put("global_name", "Nelly");
        attributes.put("avatar", "8342729096ea3675442027381ff50dfe");
        attributes.put("email", "nelly@example.com");
        return attributes;
    }

    @Test
    void mapsDiscordAttributes() {
        DiscordUser user = DiscordUser.from(attributes());

        assertThat(user.id()).isEqualTo("80351110224678912");
        assertThat(user.username()).isEqualTo("nelly");
        assertThat(user.displayName()).isEqualTo("Nelly");
        assertThat(user.email()).isEqualTo("nelly@example.com");
        assertThat(user.avatarUrl()).isEqualTo(
                "https://cdn.discordapp.com/avatars/80351110224678912/8342729096ea3675442027381ff50dfe.png");
    }

    @Test
    void animatedAvatarIsGif() {
        Map<String, Object> attributes = attributes();
        attributes.put("avatar", "a_1234");

        assertThat(DiscordUser.from(attributes).avatarUrl()).endsWith("/a_1234.gif");
    }

    @Test
    void displayNameFallsBackToUsername() {
        Map<String, Object> attributes = attributes();
        attributes.remove("global_name");

        assertThat(DiscordUser.from(attributes).displayName()).isEqualTo("nelly");
    }

    @Test
    void missingOptionalFieldsAreNull() {
        Map<String, Object> attributes = attributes();
        attributes.remove("avatar");
        attributes.remove("email");

        DiscordUser user = DiscordUser.from(attributes);

        assertThat(user.avatarUrl()).isNull();
        assertThat(user.email()).isNull();
    }

    @Test
    void missingIdIsRejected() {
        Map<String, Object> attributes = attributes();
        attributes.remove("id");

        assertThatThrownBy(() -> DiscordUser.from(attributes)).isInstanceOf(IllegalArgumentException.class);
    }
}
