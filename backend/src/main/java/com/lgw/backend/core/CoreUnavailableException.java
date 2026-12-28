package com.lgw.backend.core;

/** The core cannot be reached, did not answer in time, or is shutting down. → 503 */
public class CoreUnavailableException extends RuntimeException {

    public CoreUnavailableException(String message) {
        super(message);
    }

    public CoreUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
