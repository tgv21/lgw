package com.lgw.backend.core;

import com.lgw.backend.core.protocol.CoreEvent;
import com.lgw.backend.core.protocol.CoreProtocol;
import java.util.List;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/** Decodes the raw JSON messages of the connection and hands them to every {@link CoreEventListener}. */
public class CoreEventDispatcher implements CoreConnectionListener {

    private final CoreProtocol protocol;
    private final List<CoreEventListener> listeners;

    public CoreEventDispatcher(CoreProtocol protocol, List<CoreEventListener> listeners) {
        this.protocol = protocol;
        this.listeners = List.copyOf(listeners);
    }

    @Override
    public void onConnected() {
        listeners.forEach(CoreEventListener::onCoreConnected);
    }

    @Override
    public void onMessage(JsonNode message) {
        Optional<CoreEvent> event = protocol.decode(message);
        event.ifPresent(e -> listeners.forEach(listener -> listener.onEvent(e)));
    }

    @Override
    public void onDisconnected(String reason) {
        listeners.forEach(listener -> listener.onCoreDisconnected(reason));
    }
}
