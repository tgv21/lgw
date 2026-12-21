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
    /** Players per role, chosen by the host, or {@code null}: the default composition for the number of members. */
    Map<String, Integer> roles;
    /** Duration of a day and of a night chosen by the host, or {@code null}: the default one. */
    Integer phaseDurationSeconds;
    final Map<String, LobbyView.Member> members = new LinkedHashMap<>();
    String gameId;

    Lobby(String id, Instant createdAt, LobbyView.Member host, Settings settings) {
        this.id = id;
        this.createdAt = createdAt;
        this.hostId = host.id();
        apply(settings);
        members.put(host.id(), host);
    }

    void apply(Settings settings) {
        this.map = settings.map();
        this.roles = settings.roles() == null ? null : new LinkedHashMap<>(settings.roles());
        this.phaseDurationSeconds = settings.phaseDurationSeconds();
    }

    List<String> memberIds() {
        return new ArrayList<>(members.keySet());
    }

    /**
     * What the host chooses.
     *
     * @param map                  name of the map set
     * @param roles                players per role, or {@code null} for the default composition
     * @param phaseDurationSeconds duration of a day and of a night, or {@code null} for the default one
     */
    record Settings(String map, Map<String, Integer> roles, Integer phaseDurationSeconds) {
    }
}
