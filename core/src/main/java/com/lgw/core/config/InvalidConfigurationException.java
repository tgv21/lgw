package com.lgw.core.config;

/**
 * Thrown when a game configuration breaks the rules and the game cannot be started.
 */
public class InvalidConfigurationException extends Exception {

    private static final long serialVersionUID = 1L;

    public InvalidConfigurationException(String message) {
        super(message);
    }
}
