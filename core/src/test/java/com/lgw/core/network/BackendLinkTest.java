package com.lgw.core.network;

import com.lgw.core.application.MessageSender;
import com.lgw.core.protocol.ErrorMessage;
import com.lgw.core.protocol.OutgoingMessage;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackendLinkTest {

    private static final OutgoingMessage MESSAGE = new ErrorMessage("hello");

    private final BackendLink link = new BackendLink();

    @Test
    void dropsMessagesWhenNoBackendIsAttached() {
        assertFalse(link.isAttached());
        assertDoesNotThrow(() -> link.send(MESSAGE));
    }

    @Test
    void forwardsToTheAttachedBackend() {
        List<OutgoingMessage> received = new ArrayList<>();
        assertTrue(link.attach(received::add));

        link.send(MESSAGE);

        assertTrue(link.isAttached());
        assertEquals(List.of(MESSAGE), received);
    }

    @Test
    void acceptsASingleBackend() {
        List<OutgoingMessage> first = new ArrayList<>();
        List<OutgoingMessage> second = new ArrayList<>();
        link.attach(first::add);
        MessageSender other = second::add;

        assertFalse(link.attach(other));

        link.send(MESSAGE);
        assertEquals(List.of(MESSAGE), first);
        assertTrue(second.isEmpty());
    }

    @Test
    void detachesOnlyTheAttachedBackend() {
        List<OutgoingMessage> received = new ArrayList<>();
        MessageSender backend = received::add;
        link.attach(backend);

        link.detach(message -> { });
        assertTrue(link.isAttached());

        link.detach(backend);
        assertFalse(link.isAttached());
        link.send(MESSAGE);
        assertTrue(received.isEmpty());
    }

    @Test
    void canAttachAgainAfterDetach() {
        MessageSender first = message -> { };
        link.attach(first);
        link.detach(first);

        assertTrue(link.attach(message -> { }));
    }

    @Test
    void refusesANullBackend() {
        assertThrows(NullPointerException.class, () -> link.attach(null));
    }
}
