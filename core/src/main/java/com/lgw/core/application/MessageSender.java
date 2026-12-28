package com.lgw.core.application;

import com.lgw.core.protocol.OutgoingMessage;

/**
 * Sends messages to the backend. Implementations must be thread-safe: every game thread uses it.
 */
@FunctionalInterface
public interface MessageSender {

    void send(OutgoingMessage message);
}
