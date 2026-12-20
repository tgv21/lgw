package com.lgw.core.testsupport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Fake backend speaking the core protocol over a real socket.
 */
public final class TestBackendClient implements Closeable {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int READ_TIMEOUT_MS = 5000;

    private final Socket socket;
    private final BufferedReader reader;
    private final Writer writer;

    private TestBackendClient(Socket socket, BufferedReader reader, Writer writer) {
        this.socket = socket;
        this.reader = reader;
        this.writer = writer;
    }

    public static TestBackendClient connect(int port) throws IOException {
        Socket socket = new Socket("localhost", port);
        try {
            socket.setSoTimeout(READ_TIMEOUT_MS);
            BufferedReader reader =
                    new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            Writer writer = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
            return new TestBackendClient(socket, reader, writer);
        } catch (IOException | RuntimeException e) {
            socket.close();
            throw e;
        }
    }

    public void sendLine(String line) throws IOException {
        writer.write(line);
        writer.write('\n');
        writer.flush();
    }

    public void createGame(String gameId, List<String> players, Map<String, Integer> teams) throws IOException {
        ObjectNode message = MAPPER.createObjectNode().put("type", "CREATE_GAME").put("gameId", gameId);
        message.set("players", MAPPER.valueToTree(players));
        message.set("teams", MAPPER.valueToTree(teams));
        sendLine(message.toString());
    }

    public void killPlayer(String gameId, String target) throws IOException {
        sendLine(MAPPER.createObjectNode()
                .put("type", "KILL_PLAYER").put("gameId", gameId).put("target", target).toString());
    }

    /**
     * @return the next message, failing if the connection is closed or nothing arrives in time
     */
    public JsonNode receive() throws IOException {
        String line = reader.readLine();
        if (line == null) {
            throw new AssertionError("connection closed by the core");
        }
        return MAPPER.readTree(line);
    }

    /**
     * Receives the next message and checks its type.
     */
    public JsonNode receive(String expectedType) throws IOException {
        JsonNode message = receive();
        if (!expectedType.equals(message.path("type").asText())) {
            throw new AssertionError("expected " + expectedType + " but received " + message);
        }
        return message;
    }

    /**
     * @return whether the core closed the connection (end of stream) within the read timeout
     */
    public boolean isClosedByPeer() throws IOException {
        try {
            return reader.readLine() == null;
        } catch (SocketTimeoutException e) {
            return false;
        } catch (IOException e) {
            // e.g. connection reset: closed as well
            return true;
        }
    }

    /**
     * Closes the socket, then the reader and the writer. Idempotent.
     */
    @Override
    public void close() {
        try (socket; reader; writer) {
            // closed in reverse order: writer, reader, socket
        } catch (IOException e) {
            // A writer on an already closed socket may fail to flush: nothing left to release.
            if (!socket.isClosed()) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
