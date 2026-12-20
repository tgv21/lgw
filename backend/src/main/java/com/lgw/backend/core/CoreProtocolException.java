package com.lgw.backend.core;

import java.io.IOException;

/**
 * The core answered something that does not follow the protocol (invalid JSON, unexpected shape).
 *
 * <p>The connection is kept: each message is one line, so the stream is still in sync.
 */
public class CoreProtocolException extends IOException {

    public CoreProtocolException(String message, Throwable cause) {
        super(message, cause);
    }
}
