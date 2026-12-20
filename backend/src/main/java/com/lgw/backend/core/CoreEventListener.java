package com.lgw.backend.core;

import com.lgw.backend.core.protocol.CoreEvent;

/**
 * Receives the decoded messages of the core. Called from the reader thread of the connection, in order:
 * implementations must not block (and must not wait for an answer of the core there).
 */
public interface CoreEventListener {

    /** A connection to the core is open. */
    default void onCoreConnected() {
    }

    void onEvent(CoreEvent event);

    /** The connection to the core ended (crash, network, shutdown). */
    default void onCoreDisconnected(String reason) {
    }
}
