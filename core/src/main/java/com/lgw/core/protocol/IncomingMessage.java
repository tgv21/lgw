package com.lgw.core.protocol;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * A message sent by the backend to the core. Raw protocol data: fields may be missing.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = CreateGameMessage.class, name = "CREATE_GAME"),
        @JsonSubTypes.Type(value = KillPlayerMessage.class, name = "KILL_PLAYER"),
        @JsonSubTypes.Type(value = MovePlayerMessage.class, name = "MOVE_PLAYER"),
        @JsonSubTypes.Type(value = ListMapsMessage.class, name = "LIST_MAPS"),
        @JsonSubTypes.Type(value = GetMapMessage.class, name = "GET_MAP"),
        @JsonSubTypes.Type(value = UseAbilityMessage.class, name = "USE_ABILITY"),
        @JsonSubTypes.Type(value = ListRolesMessage.class, name = "LIST_ROLES"),
        @JsonSubTypes.Type(value = GetMarksMessage.class, name = "GET_MARKS"),
        @JsonSubTypes.Type(value = SendCoupleMessageMessage.class, name = "SEND_COUPLE_MESSAGE"),
        @JsonSubTypes.Type(value = SkipPhaseMessage.class, name = "SKIP_PHASE"),
        @JsonSubTypes.Type(value = BreakTieMessage.class, name = "BREAK_TIE"),
        @JsonSubTypes.Type(value = NameSuccessorMessage.class, name = "NAME_SUCCESSOR"),
        @JsonSubTypes.Type(value = RemoveCorpseMessage.class, name = "REMOVE_CORPSE"),
        @JsonSubTypes.Type(value = ListGamesMessage.class, name = "LIST_GAMES")
})
public sealed interface IncomingMessage
        permits CreateGameMessage, KillPlayerMessage, MovePlayerMessage, ListMapsMessage, GetMapMessage,
        UseAbilityMessage, ListRolesMessage, GetMarksMessage, SendCoupleMessageMessage, SkipPhaseMessage,
        BreakTieMessage, NameSuccessorMessage, RemoveCorpseMessage, ListGamesMessage {
}
