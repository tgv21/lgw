package com.lgw.backend.core;

import tools.jackson.databind.JsonNode;

/**
 * Notified of what happens on the connection to the core.
 *
 * <p>Every method is called from the reader thread of the connection, in order: {@code onConnected},
 * then each message as it arrives, then {@code onDisconnected}. Implementations must not block.
 */
public interface CoreConnectionListener {

    /** A connection to the core is open. */
    default void onConnected() {
    }

    /** The core sent a message (one JSON object). */
    void onMessage(JsonNode message);

    /**
     * The connection ended.
     *
     * @param reason why, e.g. {@code closed by core}
     */
    default void onDisconnected(String reason) {
    }
}
