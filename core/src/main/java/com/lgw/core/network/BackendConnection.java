package com.lgw.core.network;

import com.lgw.core.application.CommandHandler;
import com.lgw.core.application.MessageSender;
import com.lgw.core.protocol.ErrorMessage;
import com.lgw.core.protocol.IncomingMessage;
import com.lgw.core.protocol.MessageCodec;
import com.lgw.core.protocol.OutgoingMessage;
import com.lgw.core.protocol.ProtocolException;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The socket of the connected backend: reads newline-delimited JSON messages and hands them to the
 * {@link CommandHandler}; writes replies and game notifications (from any thread).
 */
final class BackendConnection implements MessageSender, Closeable {

    private static final System.Logger LOG = System.getLogger(BackendConnection.class.getName());

    private final Socket socket;
    private final MessageCodec codec;
    private final CommandHandler handler;
    private final BufferedReader reader;
    private final BufferedWriter writer;
    private final AtomicBoolean closed = new AtomicBoolean();
    /** Set once the farewell message is sent: nothing may be written after it. Guarded by {@code this}. */
    private boolean farewellSent;

    BackendConnection(Socket socket, MessageCodec codec, CommandHandler handler) throws IOException {
        this.socket = Objects.requireNonNull(socket, "socket");
        this.codec = Objects.requireNonNull(codec, "codec");
        this.handler = Objects.requireNonNull(handler, "handler");
        BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        BufferedWriter output;
        try {
            output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            closeQuietly(input);
            throw e;
        }
        // Owned from here on: released by close().
        this.reader = input;
        this.writer = output;
    }

    /**
     * Reads and handles messages until the backend disconnects. Blocks the calling thread.
     */
    void serve() {
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    handleLine(line);
                }
            }
        } catch (IOException e) {
            if (!socket.isClosed()) {
                LOG.log(System.Logger.Level.WARNING, "backend connection lost", e);
            }
        } finally {
            close();
        }
    }

    private void handleLine(String line) {
        try {
            IncomingMessage message = codec.decode(line);
            handler.handle(message).ifPresent(this::send);
        } catch (ProtocolException e) {
            send(new ErrorMessage(e.getMessage()));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "failed to handle message: " + line, e);
            send(new ErrorMessage("internal error"));
        }
    }

    @Override
    public synchronized void send(OutgoingMessage message) {
        if (farewellSent || closed.get()) {
            LOG.log(System.Logger.Level.DEBUG, "connection closing, dropping {0}", message);
            return;
        }
        try {
            writer.write(codec.encode(message));
            writer.write('\n');
            writer.flush();
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "cannot send to backend: " + message, e);
        }
    }

    /**
     * Sends a last message, ends the output stream (the backend reads the message, then end of stream)
     * and closes the connection. Does nothing if the connection is already closed.
     */
    void sendAndClose(OutgoingMessage farewell) {
        synchronized (this) {
            if (closed.get()) {
                return;
            }
            send(farewell);
            farewellSent = true;
            try {
                socket.shutdownOutput();
            } catch (IOException e) {
                LOG.log(System.Logger.Level.DEBUG, "cannot shut down the backend output", e);
            }
        }
        close();
    }

    /**
     * Closes the socket, then the reader and the writer. Idempotent, safe from any thread.
     *
     * <p>The socket is closed first so that a thread blocked in {@code readLine()} is released
     * before the reader (whose lock it holds) is closed.
     */
    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        closeQuietly(socket);
        closeQuietly(reader);
        closeQuietly(writer);
    }

    boolean isClosed() {
        return closed.get();
    }

    private static void closeQuietly(Closeable resource) {
        try {
            resource.close();
        } catch (IOException e) {
            LOG.log(System.Logger.Level.DEBUG, "error while closing " + resource, e);
        }
    }
}
