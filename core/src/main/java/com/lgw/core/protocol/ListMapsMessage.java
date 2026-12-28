package com.lgw.core.protocol;

/**
 * {@code LIST_MAPS}: asks for a summary of every map set known by the core. Answered by {@code MAP_LIST}.
 */
public record ListMapsMessage() implements IncomingMessage {
}
