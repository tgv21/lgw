package com.lgw.core.game.event;

import com.lgw.core.domain.PlayerId;

import java.util.Objects;

/**
 * A lover sends a message to the other lover of their couple, on the chat of the couple.
 *
 * @param sender the lover writing
 * @param text   the message (checked by the game: not blank, at most
 *               {@link com.lgw.core.game.Game#MAX_COUPLE_MESSAGE_LENGTH} characters)
 */
public record SendCoupleMessageEvent(PlayerId sender, String text) implements GameEvent {

    public SendCoupleMessageEvent {
        Objects.requireNonNull(sender, "sender");
        Objects.requireNonNull(text, "text");
    }
}
