package com.lgw.core.protocol;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.ObjectWriter;

/**
 * Converts protocol messages from/to JSON. One message = one JSON object on a single line.
 * Thread-safe.
 */
public final class MessageCodec {

    private final ObjectReader reader;
    private final ObjectWriter writer;

    public MessageCodec() {
        ObjectMapper mapper = new ObjectMapper()
                // Forward compatibility: the backend may send fields this core version ignores.
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        this.reader = mapper.readerFor(IncomingMessage.class);
        this.writer = mapper.writerFor(OutgoingMessage.class);
    }

    public IncomingMessage decode(String line) throws ProtocolException {
        if (line == null || line.isBlank()) {
            throw new ProtocolException("empty message");
        }
        try {
            IncomingMessage message = reader.readValue(line);
            if (message == null) {
                throw new ProtocolException("empty message");
            }
            return message;
        } catch (JsonProcessingException e) {
            throw new ProtocolException("malformed message: " + e.getOriginalMessage(), e);
        }
    }

    /**
     * @return the JSON form of the message, without line terminator
     */
    public String encode(OutgoingMessage message) {
        try {
            return writer.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot encode " + message, e);
        }
    }
}
