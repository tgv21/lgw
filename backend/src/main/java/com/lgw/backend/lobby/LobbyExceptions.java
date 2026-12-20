package com.lgw.backend.lobby;

/** Errors of lobby operations, turned into HTTP responses by {@link LobbyExceptionHandler}. */
public final class LobbyExceptions {

    private LobbyExceptions() {
    }

    /** No lobby with this id. → 404 */
    public static class LobbyNotFoundException extends RuntimeException {
        public LobbyNotFoundException(String lobbyId) {
            super("Unknown lobby: " + lobbyId);
        }
    }

    /** Only the host may do this (change the settings, start the game). → 403 */
    public static class NotHostException extends RuntimeException {
        public NotHostException() {
            super("only the host can do this");
        }
    }

    /** The lobby is not in a state that allows it: already started, not a member, not ready… → 409 */
    public static class LobbyConflictException extends RuntimeException {
        public LobbyConflictException(String reason) {
            super(reason);
        }
    }
}
