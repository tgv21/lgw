package com.lgw.core.domain;

import java.util.Objects;

/**
 * Unique identifier of a player, as provided by the backend.
 */
public record PlayerId(String value) {

    public PlayerId {
        Objects.requireNonNull(value, "player id must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException("player id must not be blank");
        }
    }

    public static PlayerId of(String value) {
        return new PlayerId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
