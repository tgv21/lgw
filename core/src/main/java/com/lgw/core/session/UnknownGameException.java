package com.lgw.core.session;

import com.lgw.core.domain.GameId;

/**
 * Thrown when an event targets a game that does not exist or is already over.
 */
public class UnknownGameException extends Exception {

    private static final long serialVersionUID = 1L;

    public UnknownGameException(GameId gameId) {
        super("unknown game: " + gameId);
    }
}
