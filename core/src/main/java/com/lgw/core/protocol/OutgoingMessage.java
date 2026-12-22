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
        @JsonSubTypes.Type(value = PlayerMovedMessage.class, name = "PLAYER_MOVED"),
        @JsonSubTypes.Type(value = EventRejectedMessage.class, name = "EVENT_REJECTED"),
        @JsonSubTypes.Type(value = GameEndedMessage.class, name = "GAME_ENDED"),
        @JsonSubTypes.Type(value = ErrorMessage.class, name = "ERROR"),
        @JsonSubTypes.Type(value = CoreShutdownMessage.class, name = "CORE_SHUTDOWN"),
        @JsonSubTypes.Type(value = MapListMessage.class, name = "MAP_LIST"),
        @JsonSubTypes.Type(value = MapDetailsMessage.class, name = "MAP_DETAILS"),
        @JsonSubTypes.Type(value = MapNotFoundMessage.class, name = "MAP_NOT_FOUND"),
        @JsonSubTypes.Type(value = RoleListMessage.class, name = "ROLE_LIST"),
        @JsonSubTypes.Type(value = PhaseChangedMessage.class, name = "PHASE_CHANGED"),
        @JsonSubTypes.Type(value = VoteCastMessage.class, name = "VOTE_CAST"),
        @JsonSubTypes.Type(value = VoteResultMessage.class, name = "VOTE_RESULT"),
        @JsonSubTypes.Type(value = PlayerMarkedMessage.class, name = "PLAYER_MARKED"),
        @JsonSubTypes.Type(value = MarksMessage.class, name = "MARKS"),
        @JsonSubTypes.Type(value = QueryRejectedMessage.class, name = "QUERY_REJECTED"),
        @JsonSubTypes.Type(value = RoleSeenMessage.class, name = "ROLE_SEEN"),
        @JsonSubTypes.Type(value = RoleAnnouncedMessage.class, name = "ROLE_ANNOUNCED"),
        @JsonSubTypes.Type(value = PlayerProtectedMessage.class, name = "PLAYER_PROTECTED"),
        @JsonSubTypes.Type(value = IdiotRevealedMessage.class, name = "IDIOT_REVEALED"),
        @JsonSubTypes.Type(value = LonersSpottedMessage.class, name = "LONERS_SPOTTED"),
        @JsonSubTypes.Type(value = CorpseAppearedMessage.class, name = "CORPSE_APPEARED"),
        @JsonSubTypes.Type(value = CorpseRemovedMessage.class, name = "CORPSE_REMOVED"),
        @JsonSubTypes.Type(value = PlayerRevivedMessage.class, name = "PLAYER_REVIVED")
})
public sealed interface OutgoingMessage
        permits GameCreatedMessage, GameRejectedMessage, PlayerKilledMessage, PlayerMovedMessage,
        EventRejectedMessage, GameEndedMessage, ErrorMessage, CoreShutdownMessage,
        MapListMessage, MapDetailsMessage, MapNotFoundMessage, RoleListMessage, PhaseChangedMessage,
        VoteCastMessage, VoteResultMessage, PlayerMarkedMessage, MarksMessage, QueryRejectedMessage,
        RoleSeenMessage, RoleAnnouncedMessage, PlayerProtectedMessage, IdiotRevealedMessage, LonersSpottedMessage,
        CorpseAppearedMessage, CorpseRemovedMessage, PlayerRevivedMessage {
}
