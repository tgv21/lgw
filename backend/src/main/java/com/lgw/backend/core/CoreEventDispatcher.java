package com.lgw.backend.core;

import com.lgw.backend.core.protocol.CoreProtocol;
import tools.jackson.databind.JsonNode;

/** Decodes the raw JSON messages of the connection and hands them to a {@link CoreEventListener}. */
public class CoreEventDispatcher implements CoreConnectionListener {

    private final CoreProtocol protocol;
    private final CoreEventListener listener;

    public CoreEventDispatcher(CoreProtocol protocol, CoreEventListener listener) {
        this.protocol = protocol;
        this.listener = listener;
    }

    @Override
    public void onMessage(JsonNode message) {
        protocol.decode(message).ifPresent(listener::onEvent);
    }

    @Override
    public void onDisconnected(String reason) {
        listener.onCoreDisconnected(reason);
    }
}
