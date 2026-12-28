package com.lgw.core.protocol;

import java.util.List;

/**
 * {@code GAME_LIST}: the running games. The {@code GAME_ENDED} of a game that is no longer listed was sent before.
 *
 * @param gameIds ids of the running games, sorted
 */
public record GameListMessage(List<String> gameIds) implements OutgoingMessage {
}
