package com.lgw.backend.lobby;

/** Life of a lobby. */
public enum LobbyStatus {
    /** Players join and leave, the host chooses the map and the teams. */
    WAITING,
    /** The host started the game: the configuration is with the core. */
    STARTING,
    /** The game runs: see {@link LobbyView#gameId()}. The members are fixed. */
    STARTED,
    /** The game is over (ended or interrupted): the lobby is closed and no longer listed. */
    CLOSED
}
