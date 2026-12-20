package com.lgw.backend.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;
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

    record Ack(boolean ok, String error) {
    }

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final AtomicInteger connections = new AtomicInteger();
    /** Raw lines received by the fake core. */
    private final BlockingQueue<String> received = new LinkedBlockingQueue<>();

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
        return new CoreSocketClient(new CoreProperties("localhost", port, Duration.ofMillis(500), Duration.ofMillis(500),
                new CoreProperties.Reconnect(Duration.ofMillis(50), Duration.ofMillis(200))), mapper);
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

    /**
     * Fake core answering every line with {@code responder(line)},
     * closing the connection after {@code maxLines} lines (-1 = never).
     */
    private void serve(int maxLines, UnaryOperator<String> responder) {
        Thread.ofVirtual().start(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept();
                     BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                     PrintWriter out = new PrintWriter(s.getOutputStream(), true, StandardCharsets.UTF_8)) {
                    connections.incrementAndGet();
                    String line;
                    int count = 0;
                    while ((line = in.readLine()) != null) {
                        received.add(line);
                        out.println(responder.apply(line));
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

    /** Fake core sending every JSON line back unchanged. */
    private void serveEcho(int maxLines) {
        serve(maxLines, UnaryOperator.identity());
    }

    @Test
    void sendsJsonAndReadsTypedResponse() throws Exception {
        serve(-1, line -> "{\"ok\":true,\"error\":null}");
        client = clientFor(server.getLocalPort());

        Ack ack = client.request(new Move("move", "loup", 3, 4), Ack.class);

        assertThat(ack).isEqualTo(new Ack(true, null));
        JsonNode sent = jsonMapper.readTree(received.poll(1, TimeUnit.SECONDS));
        assertThat(sent.get("type").asString()).isEqualTo("move");
        assertThat(sent.get("player").asString()).isEqualTo("loup");
        assertThat(sent.get("x").asInt()).isEqualTo(3);
        assertThat(sent.get("y").asInt()).isEqualTo(4);
    }

    @Test
    void roundTripsRecordsWithUnicodeAndLineBreaks() throws IOException {
        serveEcho(-1);
        client = clientFor(server.getLocalPort());
        Move move = new Move("chat", "Loup-garou é 🐺\nligne 2", -1, 0);

        assertThat(client.request(move, Move.class)).isEqualTo(move);
        assertThat(client.isConnected()).isTrue();
        assertThat(connections).hasValue(1);
    }

    @Test
    void messageIsSentOnOneLineEvenWithIndentingMapper() throws Exception {
        serveEcho(-1);
        JsonMapper indenting = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();
        client = clientFor(server.getLocalPort(), indenting);

        client.request(Map.of("type", "ping", "lines", List.of("a\nb", "c")));

        String line = received.poll(1, TimeUnit.SECONDS);
        assertThat(line).doesNotContain("\n", "\r").startsWith("{").endsWith("}");
        assertThat(jsonMapper.readTree(line).get("lines").get(0).asString()).isEqualTo("a\nb");
    }

    @Test
    void readsUntypedResponseAsTree() throws IOException {
        serve(-1, line -> "{\"phase\":\"night\",\"alive\":[\"a\",\"b\"]}");
        client = clientFor(server.getLocalPort());

        JsonNode state = client.request(Map.of("type", "state"));

        assertThat(state.get("phase").asString()).isEqualTo("night");
        assertThat(state.get("alive")).hasSize(2);
    }

    @Test
    void invalidJsonResponseIsAProtocolErrorAndKeepsTheConnection() throws IOException {
        serve(-1, line -> line.contains("bad") ? "not json" : "{\"ok\":true}");
        client = clientFor(server.getLocalPort());

        assertThatThrownBy(() -> client.request(Map.of("type", "bad"), Ack.class))
                .isInstanceOf(CoreProtocolException.class)
                .hasMessageContaining("not json");
        assertThatThrownBy(() -> client.request(Map.of("type", "bad")))
                .isInstanceOf(CoreProtocolException.class);

        assertThat(client.isConnected()).isTrue();
        assertThat(client.request(Map.of("type", "good"), Ack.class).ok()).isTrue();
        assertThat(connections).hasValue(1);
    }

    @Test
    void responseOfWrongShapeIsAProtocolError() {
        serve(-1, line -> "{\"ok\":\"maybe\"}");
        client = clientFor(server.getLocalPort());

        assertThatThrownBy(() -> client.request(Map.of("type", "ping"), Ack.class))
                .isInstanceOf(CoreProtocolException.class);
    }

    @Test
    void nullMessageIsRejected() {
        client = clientFor(server.getLocalPort());

        assertThatThrownBy(() -> client.request(null, Ack.class)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.request(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void connectIsIdempotent() throws IOException {
        serveEcho(-1);
        client = clientFor(server.getLocalPort());

        client.connect();
        client.connect();
        client.request(Map.of("type", "ping"));

        assertThat(connections).hasValue(1);
    }

    @Test
    void reconnectsAfterCoreClosedConnection() throws IOException {
        serveEcho(1);
        client = clientFor(server.getLocalPort());
        Move first = new Move("move", "a", 1, 1);
        Move second = new Move("move", "a", 2, 2);

        assertThat(client.request(first, Move.class)).isEqualTo(first);
        // The core closed the socket after one line: the next request fails or reconnects.
        Move response;
        try {
            response = client.request(second, Move.class);
        } catch (IOException e) {
            assertThat(e).isNotInstanceOf(CoreProtocolException.class);
            assertThat(client.isConnected()).isFalse();
            response = client.request(second, Move.class);
        }
        assertThat(response).isEqualTo(second);
        assertThat(connections.get()).isGreaterThanOrEqualTo(2);
    }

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
        assertThat(client.isConnected()).isTrue();

        hangUp.countDown();

        // No request is made: the reader thread notices the end of the stream by itself.
        waitUntil(() -> !client.isConnected(), "the client sees the connection closed");
    }

    @Test
    void pendingRequestFailsAtOnceWhenCoreClosesTheConnection() {
        Thread.ofVirtual().start(() -> {
            try (Socket s = server.accept();
                 BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))) {
                in.readLine();
            } catch (IOException ignored) {
                // closes the connection without answering
            }
        });
        client = clientFor(server.getLocalPort());

        assertThatThrownBy(() -> client.request(Map.of("type", "ping")))
                .isInstanceOf(IOException.class)
                .isNotInstanceOf(SocketTimeoutException.class)
                .hasMessageContaining("closed by core");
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

        waitUntil(() -> accepted.get() >= 2 && client.isConnected(), "the client reconnects");
        Move move = new Move("move", "a", 1, 2);
        assertThat(client.request(move, Move.class)).isEqualTo(move);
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
        assertThat(client.request(Map.of("type", "ping")).get("type").asString()).isEqualTo("ping");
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
        serveEcho(-1);
        client = clientFor(server.getLocalPort());
        client.start();
        waitUntil(client::isConnected, "the client connects");

        client.close();
        Thread.sleep(300);

        assertThat(client.isConnected()).isFalse();
        assertThat(connections).hasValue(1);
        assertThatThrownBy(() -> client.request(Map.of("type", "ping")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("closed");
    }

    @Test
    void durationsAreLoggedReadably() {
        assertThat(CoreSocketClient.format(Duration.ofSeconds(30))).isEqualTo("30s");
        assertThat(CoreSocketClient.format(Duration.ofMillis(1500))).isEqualTo("1500ms");
        assertThat(CoreSocketClient.format(Duration.ofMillis(200))).isEqualTo("200ms");
    }

    @Test
    void failsWhenCoreIsNotListening() throws IOException {
        int port = server.getLocalPort();
        server.close();
        client = clientFor(port);

        assertThatThrownBy(client::connect).isInstanceOf(IOException.class);
        assertThat(client.isConnected()).isFalse();
    }

    @Test
    void timesOutWhenCoreDoesNotAnswer() throws Exception {
        CountDownLatch accepted = new CountDownLatch(1);
        Thread.ofVirtual().start(() -> {
            try (Socket s = server.accept()) {
                accepted.countDown();
                // Keep the connection open without answering.
                s.getInputStream().readNBytes(Integer.MAX_VALUE);
            } catch (IOException ignored) {
                // test finished
            }
        });
        client = clientFor(server.getLocalPort());

        assertThatThrownBy(() -> client.request(Map.of("type", "ping")))
                .isInstanceOf(SocketTimeoutException.class);
        assertThat(accepted.await(1, TimeUnit.SECONDS)).isTrue();
        assertThat(client.isConnected()).isFalse();
    }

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
    void closeDropsTheConnection() throws IOException {
        serveEcho(-1);
        client = clientFor(server.getLocalPort());
        client.connect();

        client.close();

        assertThat(client.isConnected()).isFalse();
    }
}
