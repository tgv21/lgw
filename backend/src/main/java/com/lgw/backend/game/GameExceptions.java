package com.lgw.backend.game;

/**
 * Errors of game operations, turned into HTTP responses by {@link GameExceptionHandler}.
 * See also {@link com.lgw.backend.core.CoreUnavailableException} (→ 503).
 */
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

    /** The logged-in user may not do this in the game, e.g. move another player. → 403 */
    public static class NotAllowedException extends RuntimeException {
        public NotAllowedException(String reason) {
            super(reason);
        }
    }

    /** The core (referee) refused an event, e.g. killing a dead player or moving too far. → 409 */
    public static class EventRejectedException extends RuntimeException {
        public EventRejectedException(String reason) {
            super(reason);
        }
    }
}
