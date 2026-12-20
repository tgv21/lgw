package com.lgw.core.map;

/**
 * Thrown when a map set breaks the structural rules (unknown node, disconnected graph, bad spawns...).
 */
public class InvalidMapException extends Exception {

    private static final long serialVersionUID = 1L;

    public InvalidMapException(String message) {
        super(message);
    }

    public InvalidMapException(String message, Throwable cause) {
        super(message, cause);
    }
}
