package com.lgw.core.protocol;

/**
 * {@code LIST_ROLES}: asks for every role known by the core. Answered by {@code ROLE_LIST}.
 */
public record ListRolesMessage() implements IncomingMessage {
}
