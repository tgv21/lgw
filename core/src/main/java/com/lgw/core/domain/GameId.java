package com.lgw.core.domain;

import java.util.Objects;

/**
 * Unique identifier of a game, chosen by the backend when it requests the game creation.
 */
public record GameId(String value) {

    public GameId {
        Objects.requireNonNull(value, "game id must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException("game id must not be blank");
        }
    }

    public static GameId of(String value) {
        return new GameId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
