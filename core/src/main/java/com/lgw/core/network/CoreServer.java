package com.lgw.core.network;

import com.lgw.core.application.CommandHandler;
import com.lgw.core.protocol.CoreShutdownMessage;
import com.lgw.core.protocol.ErrorMessage;
import com.lgw.core.protocol.MessageCodec;
import com.lgw.core.protocol.OutgoingMessage;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Socket server accepting a single backend at a time.
 *
 * <p>While a backend is connected, any other incoming connection receives an {@code ERROR} message
 * and is closed. Once the backend disconnects, a new one may connect; running games keep going.
 */
public final class CoreServer implements Closeable {

    static final String ALREADY_CONNECTED = "a backend is already connected";
    public static final String SHUTDOWN_REASON = "core is shutting down";

    private static final System.Logger LOG = System.getLogger(CoreServer.class.getName());

    private final int requestedPort;
    private final MessageCodec codec;
    private final CommandHandler handler;
    private final BackendLink link;
    private final AtomicReference<BackendConnection> connection = new AtomicReference<>();
    private final AtomicBoolean closing = new AtomicBoolean();
    private volatile ServerSocket serverSocket;
    private Thread acceptor;

    /**
     * @param port port to listen on; {@code 0} picks a free port (see {@link #port()})
     */
    public CoreServer(int port, MessageCodec codec, CommandHandler handler, BackendLink link) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("invalid port: " + port);
        }
        this.requestedPort = port;
        this.codec = Objects.requireNonNull(codec, "codec");
        this.handler = Objects.requireNonNull(handler, "handler");
        this.link = Objects.requireNonNull(link, "link");
    }

    public synchronized void start() throws IOException {
        if (serverSocket != null) {
            throw new IllegalStateException("server already started");
        }
        serverSocket = new ServerSocket(requestedPort);
        acceptor = Thread.ofPlatform().name("core-acceptor").start(this::acceptLoop);
        LOG.log(System.Logger.Level.INFO, "core listening on port {0,number,#}", port());
    }

    /**
     * @return the port actually listened on
     */
    public int port() {
        ServerSocket socket = serverSocket;
        if (socket == null) {
            throw new IllegalStateException("server not started");
        }
        return socket.getLocalPort();
    }

    public boolean hasBackend() {
        return connection.get() != null;
    }

    private void acceptLoop() {
        while (!serverSocket.isClosed()) {
            try {
                handleNewConnection(serverSocket.accept());
            } catch (IOException e) {
                if (!serverSocket.isClosed()) {
                    LOG.log(System.Logger.Level.WARNING, "failed to accept a connection", e);
                }
            }
        }
    }

    private void handleNewConnection(Socket socket) {
        if (connection.get() != null) {
            reject(socket);
            return;
        }
        BackendConnection backend;
        try {
            backend = new BackendConnection(socket, codec, handler);
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "cannot open the backend streams", e);
            closeQuietly(socket);
            return;
        }
        if (!connection.compareAndSet(null, backend)) {
            reject(socket);
            backend.close();
            return;
        }
        link.attach(backend);
        LOG.log(System.Logger.Level.INFO, "backend connected from {0}", socket.getRemoteSocketAddress());
        Thread.ofPlatform().name("backend-connection").start(() -> {
            try {
                backend.serve();
            } finally {
                link.detach(backend);
                connection.compareAndSet(backend, null);
                LOG.log(System.Logger.Level.INFO, "backend disconnected");
            }
        });
    }

    private void reject(Socket socket) {
        try (socket; Writer writer = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)) {
            writer.write(codec.encode(new ErrorMessage(ALREADY_CONNECTED)));
            writer.write('\n');
            writer.flush();
        } catch (IOException e) {
            LOG.log(System.Logger.Level.DEBUG, "error while rejecting a connection", e);
        }
        LOG.log(System.Logger.Level.WARNING, "rejected a connection: {0}", ALREADY_CONNECTED);
    }

    /**
     * Blocks until the server is closed (from another thread or a shutdown hook).
     */
    public void awaitTermination() throws InterruptedException {
        Thread current;
        synchronized (this) {
            current = acceptor;
        }
        if (current == null) {
            throw new IllegalStateException("server not started");
        }
        current.join();
    }

    /**
     * Stops listening, disconnects the backend and waits for the acceptor thread. Idempotent.
     */
    @Override
    public void close() throws IOException {
        close(new CoreShutdownMessage(SHUTDOWN_REASON, List.of()));
    }

    /**
     * Stops listening, sends {@code farewell} to the connected backend so that it knows the core is
     * going away (instead of seeing a bare disconnection), then disconnects it. Idempotent: the
     * farewell is sent at most once.
     */
    public void close(OutgoingMessage farewell) throws IOException {
        Objects.requireNonNull(farewell, "farewell");
        ServerSocket socket;
        Thread current;
        synchronized (this) {
            socket = serverSocket;
            current = acceptor;
        }
        if (socket == null || !closing.compareAndSet(false, true)) {
            return;
        }
        socket.close();
        // No connection can be registered once the acceptor has exited.
        try {
            current.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        BackendConnection backend = connection.get();
        if (backend != null) {
            backend.sendAndClose(farewell);
        }
        LOG.log(System.Logger.Level.INFO, "core server closed");
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException e) {
            LOG.log(System.Logger.Level.DEBUG, "error while closing a socket", e);
        }
    }
}
