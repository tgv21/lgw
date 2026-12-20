package com.lgw.core.protocol;

/**
 * {@code ERROR}: a message could not be understood, or the connection was refused.
 *
 * @param reason description of the problem
 */
public record ErrorMessage(String reason) implements OutgoingMessage {
}
