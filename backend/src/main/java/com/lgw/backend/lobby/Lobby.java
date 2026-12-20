package com.lgw.backend.lobby;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A lobby, mutable. Not thread-safe by itself: {@link LobbyService} synchronizes on it. */
final class Lobby {

    final String id;
    final Instant createdAt;
    LobbyStatus status = LobbyStatus.WAITING;
    String hostId;
    String map;
    /** Chosen by the host, or {@code null}: the default composition for the number of members. */
    Map<String, Integer> teams;
    final Map<String, LobbyView.Member> members = new LinkedHashMap<>();
    String gameId;

    Lobby(String id, Instant createdAt, LobbyView.Member host, String map, Map<String, Integer> teams) {
        this.id = id;
        this.createdAt = createdAt;
        this.hostId = host.id();
        this.map = map;
        this.teams = teams == null ? null : new LinkedHashMap<>(teams);
        members.put(host.id(), host);
    }

    List<String> memberIds() {
        return new ArrayList<>(members.keySet());
    }
}
