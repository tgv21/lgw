package com.lgw.core.protocol;

/**
 * {@code GET_MAP}: asks for the full description of a map set. Answered by {@code MAP_DETAILS} or
 * {@code MAP_NOT_FOUND}.
 *
 * @param map name of the map set
 */
public record GetMapMessage(String map) implements IncomingMessage {
}
