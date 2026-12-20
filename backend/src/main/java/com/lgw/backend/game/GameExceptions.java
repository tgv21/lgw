package com.lgw.backend.game;

/** Errors of game operations, turned into HTTP responses by {@link GameExceptionHandler}. */
public final class GameExceptions {

    private GameExceptions() {
    }

    /** No game with this id is known by the backend. → 404 */
    public static class GameNotFoundException extends RuntimeException {
        public GameNotFoundException(String gameId) {
            super("Unknown game: " + gameId);
        }
    }

    /** The core refused the game configuration. → 422 */
    public static class GameRejectedException extends RuntimeException {
        public GameRejectedException(String reason) {
            super(reason);
        }
    }

    /** The core (referee) refused an event, e.g. killing a dead player. → 409 */
    public static class EventRejectedException extends RuntimeException {
        public EventRejectedException(String reason) {
            super(reason);
        }
    }

    /** The core cannot be reached, did not answer in time, or is shutting down. → 503 */
    public static class CoreUnavailableException extends RuntimeException {
        public CoreUnavailableException(String message) {
            super(message);
        }

        public CoreUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
