package com.lgw.backend.core.protocol;

import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

/** Converts the core's JSON messages into {@link CoreEvent}s. Thread-safe. */
public class CoreProtocol {

    private static final Logger log = LoggerFactory.getLogger(CoreProtocol.class);

    private final ObjectReader eventReader;

    public CoreProtocol(JsonMapper jsonMapper) {
        // Forward compatibility: a newer core may add fields.
        this.eventReader = jsonMapper.readerFor(CoreEvent.class)
                .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /**
     * @return the event, or empty (and a warning in the logs) if the message has an unknown type
     *         or does not have the expected fields
     */
    public Optional<CoreEvent> decode(JsonNode message) {
        try {
            return Optional.ofNullable(eventReader.readValue(message));
        } catch (JacksonException e) {
            log.warn("Ignoring unsupported message from core: {} ({})", message, e.getOriginalMessage());
            return Optional.empty();
        }
    }
}
