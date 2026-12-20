package com.lgw.backend.core;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectWriter;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * TCP client to the core.
 *
 * <p>Protocol (details in {@code docs/protocol-core.md}, to be written): newline-delimited JSON
 * in UTF-8. Each request is one compact JSON document on one line, answered by one JSON document
 * on one line, in the order of the requests. Serialization uses Jackson.
 *
 * <p>Each connection has a reader thread that reads the responses as they arrive. It notices at once
 * when the core closes the connection: the loss is logged, pending requests fail, and once
 * {@link #start()} was called the client reconnects in the background, with an exponential backoff
 * (see {@link CoreProperties.Reconnect}). A request made while disconnected tries to connect directly.
 */
public class CoreSocketClient implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(CoreSocketClient.class);

    private final CoreProperties properties;
    private final JsonMapper jsonMapper;
    private final ObjectWriter lineWriter;
    /** Guards connection changes and writes, so a request and its place in the queue stay in order. */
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
     * Sends a message to the core as JSON and reads its JSON response.
     *
     * @param message      the request, serialized with Jackson
     * @param responseType the class the response is read into
     * @return the response of the core
     * @throws CoreProtocolException if the response is not valid JSON for {@code responseType}
     * @throws IOException           if the core cannot be reached, closes the connection or does not answer
     *                               in time; the connection is then dropped and reopened
     */
    public <T> T request(Object message, Class<T> responseType) throws IOException {
        String response = exchange(toJsonLine(message));
        try {
            return jsonMapper.readValue(response, responseType);
        } catch (JacksonException e) {
            throw new CoreProtocolException("Invalid response from core: " + abbreviate(response), e);
        }
    }

    /**
     * Sends a message to the core as JSON and returns its response as a JSON tree,
     * for responses whose shape is not known in advance.
     *
     * @see #request(Object, Class)
     */
    public JsonNode request(Object message) throws IOException {
        String response = exchange(toJsonLine(message));
        try {
            return jsonMapper.readTree(response);
        } catch (JacksonException e) {
            throw new CoreProtocolException("Invalid response from core: " + abbreviate(response), e);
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
                current.close(new IOException("Core client closed"));
                current = null;
                log.info("Disconnected from core");
            }
        } finally {
            lock.unlock();
        }
        if (reconnecting != null) {
            reconnecting.interrupt();
        }
    }

    private String toJsonLine(Object message) {
        if (message == null) {
            throw new IllegalArgumentException("A core message cannot be null");
        }
        // Compact output: JSON escapes line breaks inside strings, so the document fits on one line.
        return lineWriter.writeValueAsString(message);
    }

    /** Writes one line and waits for the matching response line, read by the reader thread. */
    private String exchange(String line) throws IOException {
        CompletableFuture<String> response = new CompletableFuture<>();
        Connection connection;
        lock.lock();
        try {
            connection = connectUnlocked("");
            connection.pending.add(response);
            try {
                connection.writer.write(line);
                connection.writer.write('\n');
                connection.writer.flush();
            } catch (IOException e) {
                connectionLost(connection, "write failed: " + e.getMessage(), e);
                throw e;
            }
        } finally {
            lock.unlock();
        }

        try {
            return response.get(properties.readTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            // A late response would be matched with the next request: drop the connection to stay in sync.
            SocketTimeoutException timeout = new SocketTimeoutException(
                    "Core did not answer within " + format(properties.readTimeout()));
            connectionLost(connection, "no response within " + format(properties.readTimeout()), timeout);
            throw timeout;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException io) {
                throw io;
            }
            throw new IOException("Core request failed", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for the core", e);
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
        Thread.ofVirtual().name("core-reader").start(() -> readLoop(connection));
        log.info("Connected to core at {}:{}{}", properties.host(), properties.port(), logSuffix);
        return connection;
    }

    /** Runs on the reader thread of {@code connection} until the connection ends. */
    private void readLoop(Connection connection) {
        String reason;
        IOException cause = null;
        try {
            String line;
            while ((line = connection.reader.readLine()) != null) {
                CompletableFuture<String> response = connection.pending.poll();
                if (response == null) {
                    log.warn("Ignoring unexpected message from core: {}", abbreviate(line));
                } else {
                    response.complete(line);
                }
            }
            reason = "closed by core";
        } catch (IOException e) {
            reason = e.getMessage();
            cause = e;
        }
        connectionLost(connection, reason, cause);
    }

    /**
     * Called once a connection ends, whatever ended it. Does nothing if the connection
     * was already replaced or closed on purpose.
     */
    private void connectionLost(Connection connection, String reason, IOException cause) {
        lock.lock();
        try {
            if (current != connection) {
                return;
            }
            current = null;
            IOException failure = new IOException("Core connection lost: " + reason, cause);
            connection.close(failure);
            if (running) {
                log.warn("Connection to core at {}:{} lost ({}); reconnecting",
                        properties.host(), properties.port(), reason);
                startReconnecting(true);
            } else {
                log.warn("Connection to core at {}:{} lost ({})", properties.host(), properties.port(), reason);
            }
        } finally {
            lock.unlock();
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
                        return;
                    }
                    String attempts = attempt == 1 ? "" : " after " + attempt + " attempts";
                    connectUnlocked(afterLoss ? " (reconnected" + attempts + ")" : attempts);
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

    /** One TCP connection: its streams and the requests waiting for a response on it. */
    private static final class Connection {

        final Socket socket;
        final BufferedReader reader;
        final BufferedWriter writer;
        final Queue<CompletableFuture<String>> pending = new ConcurrentLinkedQueue<>();

        Connection(Socket socket) throws IOException {
            this.socket = socket;
            this.reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            this.writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        }

        /** Closes the streams and the socket, and fails the requests still waiting. */
        void close(IOException failure) {
            closeQuietly(writer, "writer");
            closeQuietly(reader, "reader");
            closeQuietly(socket, "socket");
            CompletableFuture<String> response;
            while ((response = pending.poll()) != null) {
                response.completeExceptionally(failure);
            }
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
