package com.lgw.backend.core;

import com.lgw.backend.core.protocol.CoreEvent;

/** Receives the decoded messages of the core. Called from the reader thread of the connection, in order. */
public interface CoreEventListener {

    void onEvent(CoreEvent event);

    /** The connection to the core ended (crash, network, shutdown). */
    void onCoreDisconnected(String reason);
}
