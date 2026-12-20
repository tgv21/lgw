package com.lgw.core.protocol;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * A message sent by the core to the backend.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = GameCreatedMessage.class, name = "GAME_CREATED"),
        @JsonSubTypes.Type(value = GameRejectedMessage.class, name = "GAME_REJECTED"),
        @JsonSubTypes.Type(value = PlayerKilledMessage.class, name = "PLAYER_KILLED"),
        @JsonSubTypes.Type(value = EventRejectedMessage.class, name = "EVENT_REJECTED"),
        @JsonSubTypes.Type(value = GameEndedMessage.class, name = "GAME_ENDED"),
        @JsonSubTypes.Type(value = ErrorMessage.class, name = "ERROR"),
        @JsonSubTypes.Type(value = CoreShutdownMessage.class, name = "CORE_SHUTDOWN")
})
public sealed interface OutgoingMessage
        permits GameCreatedMessage, GameRejectedMessage, PlayerKilledMessage,
        EventRejectedMessage, GameEndedMessage, ErrorMessage, CoreShutdownMessage {
}
