package com.lgw.core.network;

import com.lgw.core.application.MessageSender;
import com.lgw.core.protocol.OutgoingMessage;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Routes outgoing messages to the currently connected backend, if any.
 * Messages emitted while no backend is connected are dropped (and logged).
 */
public final class BackendLink implements MessageSender {

    private static final System.Logger LOG = System.getLogger(BackendLink.class.getName());

    private final AtomicReference<MessageSender> current = new AtomicReference<>();

    /**
     * @return {@code false} if another backend is already attached
     */
    public boolean attach(MessageSender backend) {
        return current.compareAndSet(null, Objects.requireNonNull(backend, "backend"));
    }

    /**
     * Detaches the backend, only if it is the one currently attached.
     */
    public void detach(MessageSender backend) {
        current.compareAndSet(backend, null);
    }

    public boolean isAttached() {
        return current.get() != null;
    }

    @Override
    public void send(OutgoingMessage message) {
        MessageSender backend = current.get();
        if (backend == null) {
            LOG.log(System.Logger.Level.WARNING, "no backend connected, dropping {0}", message);
            return;
        }
        backend.send(message);
    }
}
