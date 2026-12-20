package com.lgw.backend.game;

public enum GameStatus {
    /** The core is refereeing the game. */
    RUNNING,
    /** A single team is left: the game has winners. */
    ENDED,
    /** The core stopped the game without a winner (core shutdown). */
    INTERRUPTED
}
