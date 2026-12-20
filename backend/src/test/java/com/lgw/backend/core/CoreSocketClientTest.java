package com.lgw.backend.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Tests the client against a fake core listening on a loopback port. */
class CoreSocketClientTest {

    record Move(String type, String player, int x, int y) {
    }

    /** Records what the client reports, as {@code "connected"}, the JSON of a message, or {@code "disconnected: <reason>"}. */
    static final class RecordingListener implements CoreConnectionListener {
        final BlockingQueue<String> events = new LinkedBlockingQueue<>();

        @Override
        public void onConnected() {
            events.add("connected");
        }

        @Override
        public void onMessage(JsonNode message) {
            events.add(message.toString());
        }

        @Override
        public void onDisconnected(String reason) {
            events.add("disconnected: " + reason);
        }

        String next() throws InterruptedException {
            String event = events.poll(3, TimeUnit.SECONDS);
            assertThat(event).as("an event from the client").isNotNull();
            return event;
        }
    }

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final AtomicInteger connections = new AtomicInteger();
    /** Raw lines received by the fake core. */
    private final BlockingQueue<String> received = new LinkedBlockingQueue<>();
    private final RecordingListener listener = new RecordingListener();
    /** Output streams of the connections the fake core accepted, to push messages. */
    private final List<PrintWriter> coreOutputs = new ArrayList<>();

    private ServerSocket server;
    private CoreSocketClient client;

    @BeforeEach
    void startFakeCore() throws IOException {
        server = new ServerSocket(0);
    }

    @AfterEach
    void stop() throws IOException {
        if (client != null) {
            client.close();
        }
        server.close();
    }

    private CoreSocketClient clientFor(int port) {
        return clientFor(port, jsonMapper);
    }

    private CoreSocketClient clientFor(int port, JsonMapper mapper) {
        CoreSocketClient c = new CoreSocketClient(new CoreProperties("localhost", port, Duration.ofMillis(500),
                Duration.ofMillis(500), new CoreProperties.Reconnect(Duration.ofMillis(50), Duration.ofMillis(200))), mapper);
        c.addListener(listener);
        return c;
    }

    private static void waitUntil(BooleanSupplier condition, String description) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Timed out waiting until " + description);
            }
            Thread.sleep(10);
        }
    }

    /**
     * Fake core: records every line it receives and passes it to {@code onLine} with the output of the
     * connection. Closes a connection after {@code maxLines} lines (-1 = never).
     */
    private void serve(int maxLines, java.util.function.BiConsumer<String, PrintWriter> onLine) {
        Thread.ofVirtual().start(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept();
                     BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                     PrintWriter out = new PrintWriter(s.getOutputStream(), true, StandardCharsets.UTF_8)) {
                    connections.incrementAndGet();
                    synchronized (coreOutputs) {
                        coreOutputs.add(out);
                    }
                    String line;
                    int count = 0;
                    while ((line = in.readLine()) != null) {
                        received.add(line);
                        onLine.accept(line, out);
                        if (maxLines > 0 && ++count >= maxLines) {
                            break;
                        }
                    }
                } catch (IOException ignored) {
                    // server closed
                }
            }
        });
    }

    /** Fake core sending every line back unchanged. */
    private void serveEcho(int maxLines) {
        serve(maxLines, (line, out) -> out.println(line));
    }

    /** Fake core that only reads, so the test can push messages itself. */
    private void serveSilently() {
        serve(-1, (line, out) -> { });
    }

    private void pushFromCore(Consumer<PrintWriter> push) throws InterruptedException {
        waitUntil(() -> {
            synchronized (coreOutputs) {
                return !coreOutputs.isEmpty();
            }
        }, "the core accepted the connection");
        synchronized (coreOutputs) {
            push.accept(coreOutputs.getLast());
        }
    }

    /** Fake core accepting connections and closing each one at once, without reading. */
    private void serveAndHangUp() {
        Thread.ofVirtual().start(() -> {
            while (!server.isClosed()) {
                try {
                    server.accept().close();
                    connections.incrementAndGet();
                } catch (IOException ignored) {
                    // server closed
                }
            }
        });
    }

    // --- Sending ---

    @Test
    void sendsOneCompactJsonLinePerMessage() throws Exception {
        serveSilently();
        client = clientFor(server.getLocalPort());

        client.send(new Move("move", "loup", 3, 4));
        client.send(Map.of("type", "ping"));

        JsonNode first = jsonMapper.readTree(received.poll(1, TimeUnit.SECONDS));
        assertThat(first.get("type").asString()).isEqualTo("move");
        assertThat(first.get("player").asString()).isEqualTo("loup");
        assertThat(first.get("x").asInt()).isEqualTo(3);
        assertThat(jsonMapper.readTree(received.poll(1, TimeUnit.SECONDS)).get("type").asString()).isEqualTo("ping");
        assertThat(connections).hasValue(1);
    }

    @Test
    void messageIsSentOnOneLineEvenWithIndentingMapperAndLineBreaksInStrings() throws Exception {
        serveSilently();
        JsonMapper indenting = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();
        client = clientFor(server.getLocalPort(), indenting);

        client.send(Map.of("type", "chat", "lines", List.of("a\nb", "é 🐺")));

        String line = received.poll(1, TimeUnit.SECONDS);
        assertThat(line).doesNotContain("\n", "\r").startsWith("{").endsWith("}");
        JsonNode lines = jsonMapper.readTree(line).get("lines");
        assertThat(lines.get(0).asString()).isEqualTo("a\nb");
        assertThat(lines.get(1).asString()).isEqualTo("é 🐺");
    }

    @Test
    void nullMessageIsRejected() {
        client = clientFor(server.getLocalPort());

        assertThatThrownBy(() -> client.send(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void connectIsIdempotent() throws IOException {
        serveSilently();
        client = clientFor(server.getLocalPort());

        client.connect();
        client.connect();
        client.send(Map.of("type", "ping"));

        assertThat(connections).hasValue(1);
    }

    @Test
    void failsWhenCoreIsNotListening() throws IOException {
        int port = server.getLocalPort();
        server.close();
        client = clientFor(port);

        assertThatThrownBy(client::connect).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> client.send(Map.of("type", "ping"))).isInstanceOf(IOException.class);
        assertThat(client.isConnected()).isFalse();
    }

    // --- Receiving ---

    @Test
    void listenersSeeConnectionThenMessagesInOrder() throws Exception {
        serveEcho(-1);
        client = clientFor(server.getLocalPort());

        client.send(Map.of("n", 1));
        client.send(Map.of("n", 2));

        assertThat(listener.next()).isEqualTo("connected");
        assertThat(listener.next()).isEqualTo("{\"n\":1}");
        assertThat(listener.next()).isEqualTo("{\"n\":2}");
    }

    @Test
    void receivesMessagesTheCoreSendsOnItsOwn() throws Exception {
        serveSilently();
        client = clientFor(server.getLocalPort());
        client.connect();
        assertThat(listener.next()).isEqualTo("connected");

        pushFromCore(out -> {
            out.println("{\"type\":\"GAME_ENDED\",\"gameId\":\"g1\"}");
            out.println("{\"type\":\"GAME_ENDED\",\"gameId\":\"g2\"}");
        });

        assertThat(listener.next()).contains("g1");
        assertThat(listener.next()).contains("g2");
    }

    @Test
    void invalidLinesAreIgnoredAndTheConnectionKept() throws Exception {
        serveSilently();
        client = clientFor(server.getLocalPort());
        client.connect();
        assertThat(listener.next()).isEqualTo("connected");

        pushFromCore(out -> {
            out.println("not json");
            out.println("[1,2]");
            out.println("");
            out.println("{\"ok\":true}");
        });

        assertThat(listener.next()).isEqualTo("{\"ok\":true}");
        assertThat(client.isConnected()).isTrue();
    }

    @Test
    void aFailingListenerDoesNotStopTheOthers() throws Exception {
        serveSilently();
        client = clientFor(server.getLocalPort());
        client.addListener(message -> {
            throw new IllegalStateException("boom");
        });
        RecordingListener second = new RecordingListener();
        client.addListener(second);
        client.connect();

        pushFromCore(out -> out.println("{\"a\":1}"));
        pushFromCore(out -> out.println("{\"a\":2}"));

        assertThat(second.next()).isEqualTo("connected");
        assertThat(second.next()).isEqualTo("{\"a\":1}");
        assertThat(second.next()).isEqualTo("{\"a\":2}");
    }

    // --- Connection loss and reconnection ---

    @Test
    void detectsCoreClosingAnIdleConnection() throws Exception {
        CountDownLatch hangUp = new CountDownLatch(1);
        Thread.ofVirtual().start(() -> {
            try (Socket s = server.accept()) {
                hangUp.await();
                s.shutdownOutput();
            } catch (IOException | InterruptedException ignored) {
                // closes the connection
            }
        });
        client = clientFor(server.getLocalPort());
        client.connect();
        assertThat(listener.next()).isEqualTo("connected");

        hangUp.countDown();

        // Nothing is sent: the reader thread notices the end of the stream by itself.
        assertThat(listener.next()).isEqualTo("disconnected: closed by core");
        assertThat(client.isConnected()).isFalse();
    }

    @Test
    void reconnectsAutomaticallyAfterConnectionLoss() throws Exception {
        // First connection: closed by the core at once. Next ones: echo.
        AtomicInteger accepted = new AtomicInteger();
        Thread.ofVirtual().start(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept();
                     BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                     PrintWriter out = new PrintWriter(s.getOutputStream(), true, StandardCharsets.UTF_8)) {
                    if (accepted.incrementAndGet() == 1) {
                        continue;
                    }
                    String line;
                    while ((line = in.readLine()) != null) {
                        out.println(line);
                    }
                } catch (IOException ignored) {
                    // server closed
                }
            }
        });
        client = clientFor(server.getLocalPort());

        client.start();

        assertThat(listener.next()).isEqualTo("connected");
        assertThat(listener.next()).isEqualTo("disconnected: closed by core");
        assertThat(listener.next()).isEqualTo("connected");
        client.send(Map.of("back", true));
        assertThat(listener.next()).isEqualTo("{\"back\":true}");
    }

    @Test
    void keepsRetryingUntilTheCoreComesUp() throws Exception {
        int port = server.getLocalPort();
        server.close();
        client = clientFor(port);

        client.start();
        Thread.sleep(300); // a few failed attempts
        assertThat(client.isConnected()).isFalse();

        server = new ServerSocket(port);
        serveEcho(-1);

        waitUntil(client::isConnected, "the client connects once the core is up");
        assertThat(listener.next()).isEqualTo("connected");
    }

    @Test
    void keepsRetryingWhileTheCoreHangsUp() throws Exception {
        serveAndHangUp();
        client = clientFor(server.getLocalPort());

        client.start();

        waitUntil(() -> connections.get() >= 3, "several reconnection attempts");
    }

    @Test
    void doesNotReconnectWithoutStart() throws Exception {
        serveAndHangUp();
        client = clientFor(server.getLocalPort());
        client.connect();

        waitUntil(() -> !client.isConnected(), "the connection is lost");
        Thread.sleep(300);

        assertThat(connections).hasValue(1);
    }

    @Test
    void doesNotReconnectAfterClose() throws Exception {
        serveSilently();
        client = clientFor(server.getLocalPort());
        client.start();
        waitUntil(client::isConnected, "the client connects");
        assertThat(listener.next()).isEqualTo("connected");

        client.close();
        Thread.sleep(300);

        assertThat(listener.next()).isEqualTo("disconnected: client closed");
        assertThat(client.isConnected()).isFalse();
        assertThat(connections).hasValue(1);
        assertThatThrownBy(() -> client.send(Map.of("type", "ping")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("closed");
    }

    // --- Closing ---

    @Test
    void closeReleasesTheStreams() throws Exception {
        CountDownLatch endOfStream = new CountDownLatch(1);
        Thread.ofVirtual().start(() -> {
            try (Socket s = server.accept()) {
                if (s.getInputStream().read() == -1) {
                    endOfStream.countDown();
                }
            } catch (IOException ignored) {
                // test finished
            }
        });
        client = clientFor(server.getLocalPort());
        client.connect();

        client.close();

        assertThat(endOfStream.await(1, TimeUnit.SECONDS))
                .as("core sees the connection closed").isTrue();
    }

    @Test
    void closeIsIdempotentAndSafeWhenNeverConnected() {
        client = clientFor(server.getLocalPort());

        client.close();
        client.close();

        assertThat(client.isConnected()).isFalse();
    }

    @Test
    void durationsAreLoggedReadably() {
        assertThat(CoreSocketClient.format(Duration.ofSeconds(30))).isEqualTo("30s");
        assertThat(CoreSocketClient.format(Duration.ofMillis(1500))).isEqualTo("1500ms");
        assertThat(CoreSocketClient.format(Duration.ofMillis(200))).isEqualTo("200ms");
    }
}
