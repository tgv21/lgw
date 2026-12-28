package com.lgw.backend.core;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectWriter;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * TCP connection to the core.
 *
 * <p>Protocol (see {@code core/README.md}): newline-delimited JSON in UTF-8, one JSON object per line,
 * in both directions. The protocol is asynchronous: the core may send messages at any time (a game
 * ending, the core shutting down), so this client does not pair requests with responses. It sends
 * messages with {@link #send(Object)} and hands every received message to its
 * {@link CoreConnectionListener listeners}.
 *
 * <p>Each connection has a reader thread. It notices at once when the core closes the connection:
 * the loss is logged, listeners are told, and once {@link #start()} was called the client reconnects
 * in the background with an exponential backoff (see {@link CoreProperties.Reconnect}).
 * Sending while disconnected tries to connect directly.
 */
public class CoreSocketClient implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(CoreSocketClient.class);

    private final CoreProperties properties;
    private final JsonMapper jsonMapper;
    private final ObjectWriter lineWriter;
    private final List<CoreConnectionListener> listeners = new CopyOnWriteArrayList<>();
    /** Guards connection changes and writes. */
    private final ReentrantLock lock = new ReentrantLock();

    private Connection current;
    private boolean running;
    private boolean closed;
    private Thread reconnectThread;

    public CoreSocketClient(CoreProperties properties, JsonMapper jsonMapper) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.lineWriter = jsonMapper.writer().without(SerializationFeature.INDENT_OUTPUT);
    }

    /** Registers a listener for the connections opened from now on. */
    public void addListener(CoreConnectionListener listener) {
        listeners.add(listener);
    }

    /**
     * Turns on automatic reconnection and connects in the background, retrying until the core is reachable.
     * Called by Spring once the application is up.
     */
    public void start() {
        lock.lock();
        try {
            if (closed || running) {
                return;
            }
            running = true;
            if (current == null) {
                startReconnecting(false);
            }
        } finally {
            lock.unlock();
        }
    }

    /** Opens the connection if it is not already open. */
    public void connect() throws IOException {
        lock.lock();
        try {
            connectUnlocked("");
        } finally {
            lock.unlock();
        }
    }

    public boolean isConnected() {
        lock.lock();
        try {
            return current != null;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Sends a message to the core as one line of compact JSON. Connects first if needed.
     *
     * @param message serialized with Jackson; must produce a JSON object
     * @throws IOException if the core cannot be reached or the write fails (the connection is then dropped)
     */
    public void send(Object message) throws IOException {
        if (message == null) {
            throw new IllegalArgumentException("A core message cannot be null");
        }
        // Compact output: JSON escapes line breaks inside strings, so the document fits on one line.
        String line = lineWriter.writeValueAsString(message);
        lock.lock();
        try {
            Connection connection = connectUnlocked("");
            try {
                connection.writer.write(line);
                connection.writer.write('\n');
                connection.writer.flush();
            } catch (IOException e) {
                drop(connection, "write failed: " + e.getMessage());
                throw e;
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Stops reconnecting and closes the reader, the writer and the socket. Called by Spring when the
     * application stops ({@code destroyMethod} of the bean, run by the JVM shutdown hook Spring Boot registers).
     */
    @Override
    public void close() {
        Thread reconnecting;
        lock.lock();
        try {
            closed = true;
            running = false;
            reconnecting = reconnectThread;
            reconnectThread = null;
            if (current != null) {
                drop(current, "client closed");
                log.info("Disconnected from core");
            }
        } finally {
            lock.unlock();
        }
        if (reconnecting != null) {
            reconnecting.interrupt();
        }
    }

    /** @param logSuffix appended to the "Connected" log line */
    private Connection connectUnlocked(String logSuffix) throws IOException {
        if (closed) {
            throw new IOException("Core client is closed");
        }
        if (current != null) {
            return current;
        }
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(properties.host(), properties.port()),
                    toMillis(properties.connectTimeout()));
            // Lets the OS notice a core that vanished without closing the connection (crash, network).
            socket.setKeepAlive(true);
        } catch (IOException e) {
            socket.close();
            throw e;
        }
        Connection connection;
        try {
            connection = new Connection(socket);
        } catch (IOException e) {
            socket.close();
            throw e;
        }
        current = connection;
        log.info("Connected to core at {}:{}{}", properties.host(), properties.port(), logSuffix);
        Thread.ofVirtual().name("core-reader").start(() -> readLoop(connection));
        return connection;
    }

    /**
     * Runs on the reader thread of {@code connection} until the connection ends. The only thread that
     * calls the listeners for this connection, so they see its events in order.
     */
    private void readLoop(Connection connection) {
        notifyListeners(CoreConnectionListener::onConnected);
        String reason;
        try {
            String line;
            while ((line = connection.reader.readLine()) != null) {
                if (!line.isBlank()) {
                    dispatch(line);
                }
            }
            reason = "closed by core";
        } catch (IOException e) {
            reason = e.getMessage();
        }
        connectionEnded(connection, reason);
    }

    private void dispatch(String line) {
        JsonNode message;
        try {
            message = jsonMapper.readTree(line);
        } catch (JacksonException e) {
            log.warn("Ignoring invalid JSON from core: {}", abbreviate(line));
            return;
        }
        if (message == null || !message.isObject()) {
            log.warn("Ignoring non-object message from core: {}", abbreviate(line));
            return;
        }
        notifyListeners(listener -> listener.onMessage(message));
    }

    /**
     * Closes a connection from outside the reader thread. The reader thread then ends and reports the
     * loss with {@code reason}. Caller holds the lock.
     */
    private void drop(Connection connection, String reason) {
        if (current == connection) {
            current = null;
        }
        connection.close(reason);
    }

    /** Called by the reader thread when its connection ended, whatever ended it. */
    private void connectionEnded(Connection connection, String readerReason) {
        String reason;
        boolean reconnect;
        lock.lock();
        try {
            reason = connection.closeReason != null ? connection.closeReason : readerReason;
            boolean wasCurrent = current == connection;
            if (wasCurrent) {
                current = null;
            }
            connection.close(reason);
            reconnect = running && !closed;
            if (!closed) {
                log.warn("Connection to core at {}:{} lost ({}){}", properties.host(), properties.port(),
                        reason, reconnect ? "; reconnecting" : "");
            }
            if (reconnect && current == null) {
                startReconnecting(true);
            }
        } finally {
            lock.unlock();
        }
        String finalReason = reason;
        notifyListeners(listener -> listener.onDisconnected(finalReason));
    }

    private void notifyListeners(java.util.function.Consumer<CoreConnectionListener> notification) {
        for (CoreConnectionListener listener : listeners) {
            try {
                notification.accept(listener);
            } catch (RuntimeException e) {
                log.error("Core connection listener failed", e);
            }
        }
    }

    /** Starts the background reconnection loop, unless it is already running. Caller holds the lock. */
    private void startReconnecting(boolean afterLoss) {
        if (reconnectThread != null || closed) {
            return;
        }
        reconnectThread = Thread.ofVirtual().name("core-reconnect").start(() -> reconnectLoop(afterLoss));
    }

    private void reconnectLoop(boolean afterLoss) {
        CoreProperties.Reconnect settings = properties.reconnect();
        Duration delay = settings.initialDelay();
        int attempt = 0;
        try {
            if (afterLoss) {
                Thread.sleep(delay);
            }
            while (true) {
                attempt++;
                lock.lock();
                try {
                    if (!running || current != null) {
                        reconnectThread = null;
                        return;
                    }
                    String attempts = attempt == 1 ? "" : " after " + attempt + " attempts";
                    connectUnlocked(afterLoss ? " (reconnected" + attempts + ")" : attempts);
                    // Before releasing the lock: if this connection is lost at once, startReconnecting() must not take
                    // this loop, which is over, for one still running.
                    reconnectThread = null;
                    return;
                } catch (IOException e) {
                    if (attempt == 1 && !afterLoss) {
                        // After a loss, the loss itself was already logged as a warning.
                        log.warn("Core at {}:{} is not reachable ({}); retrying with a delay from {} up to {}",
                                properties.host(), properties.port(), e.getMessage(),
                                format(settings.initialDelay()), format(settings.maxDelay()));
                    } else {
                        log.debug("Core connection attempt {} failed: {}", attempt, e.getMessage());
                    }
                } finally {
                    lock.unlock();
                }
                Thread.sleep(delay);
                delay = min(delay.multipliedBy(2), settings.maxDelay());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            lock.lock();
            try {
                if (reconnectThread == Thread.currentThread()) {
                    reconnectThread = null;
                }
            } finally {
                lock.unlock();
            }
        }
    }

    /** One TCP connection and its streams. */
    private static final class Connection {

        final Socket socket;
        final BufferedReader reader;
        final BufferedWriter writer;
        /** Set by whoever closes the connection on purpose, reported instead of the reader's error. */
        volatile String closeReason;
        private boolean closed;

        Connection(Socket socket) throws IOException {
            this.socket = socket;
            this.reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            this.writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        }

        /**
         * Closes the socket first (releasing a reader blocked in {@code readLine()}), then the streams.
         * Idempotent.
         */
        synchronized void close(String reason) {
            if (closed) {
                return;
            }
            closed = true;
            if (closeReason == null) {
                closeReason = reason;
            }
            closeQuietly(socket, "socket");
            closeQuietly(reader, "reader");
            closeQuietly(writer, "writer");
        }
    }

    private static void closeQuietly(AutoCloseable resource, String name) {
        try {
            resource.close();
        } catch (Exception e) {
            log.debug("Error while closing core {}", name, e);
        }
    }

    /** {@code 1s}, {@code 500ms}… rather than the ISO-8601 {@code PT1S}. */
    static String format(Duration duration) {
        long millis = duration.toMillis();
        return millis % 1000 == 0 ? millis / 1000 + "s" : millis + "ms";
    }

    private static Duration min(Duration a, Duration b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    private static String abbreviate(String text) {
        return text.length() <= 200 ? text : text.substring(0, 200) + "…";
    }

    private static int toMillis(Duration duration) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, duration.toMillis()));
    }
}
