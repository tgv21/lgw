package com.lgw.core.protocol;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * A message sent by the backend to the core. Raw protocol data: fields may be missing.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = CreateGameMessage.class, name = "CREATE_GAME"),
        @JsonSubTypes.Type(value = KillPlayerMessage.class, name = "KILL_PLAYER")
})
public sealed interface IncomingMessage permits CreateGameMessage, KillPlayerMessage {
}
