package com.lgw.backend.voice;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the proximity voice; it is off unless the token and the two ids are set.
 *
 * @param botToken token of the Discord bot
 * @param guildId  id of the Discord server
 * @param categoryId id of the category holding the voice channels; nothing is touched outside it
 * @param hub      name of the voice channel the players join, created if missing
 */
@ConfigurationProperties(prefix = "lgw.voice")
public record VoiceProperties(
        @DefaultValue("") String botToken,
        @DefaultValue("") String guildId,
        @DefaultValue("") String categoryId,
        @DefaultValue("Rejoindre le jeu") String hub) {

    /** Without the token, which must not end up in the logs. */
    @Override
    public String toString() {
        return "VoiceProperties[guildId=" + guildId + ", categoryId=" + categoryId + ", hub=" + hub + "]";
    }
}
