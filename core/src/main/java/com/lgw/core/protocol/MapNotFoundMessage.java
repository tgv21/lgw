package com.lgw.core.protocol;

/**
 * {@code MAP_NOT_FOUND}: answer to {@code GET_MAP} for an unknown map set.
 *
 * @param map    the requested name (may be {@code null} if it was missing)
 * @param reason description of the problem
 */
public record MapNotFoundMessage(String map, String reason) implements OutgoingMessage {
}
