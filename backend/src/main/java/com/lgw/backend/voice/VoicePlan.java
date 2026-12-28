package com.lgw.backend.voice;

import com.lgw.backend.game.VoiceGroups;
import com.lgw.backend.lobby.LobbyView;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who should be together in voice. A player appears at most once; whoever does not appear belongs in the hub.
 *
 * @param lobbies the open lobbies, by id
 * @param groups  the groups of the running games, by zone (a place of a game, or its dead players): whoever stays in a
 *                zone stays in the same room
 */
record VoicePlan(Map<String, LobbyRoom> lobbies, Map<String, Set<String>> groups) {

    record LobbyRoom(String hostName, Set<String> members) {
    }

    /**
     * A player may be in several places at once: their lobby wins (joining one abandons the games), then the game where
     * they are in play, then the one where they are dead; the most recent first.
     *
     * @param lobbies the lobbies still gathering, most recent first
     * @param games   the running games, most recent first
     */
    static VoicePlan of(List<LobbyView> lobbies, List<VoiceGroups> games) {
        Set<String> placed = new HashSet<>();
        Map<String, LobbyRoom> rooms = new LinkedHashMap<>();
        for (LobbyView lobby : lobbies) {
            Set<String> members = new LinkedHashSet<>();
            String hostName = lobby.hostId();
            for (LobbyView.Member member : lobby.members()) {
                members.add(member.id());
                if (member.id().equals(lobby.hostId()) && member.name() != null) {
                    hostName = member.name();
                }
            }
            rooms.put(lobby.id(), new LobbyRoom(hostName, notPlaced(members, placed)));
        }
        Map<String, Set<String>> groups = new LinkedHashMap<>();
        games.forEach(game -> game.inPlay().forEach((zone, players) ->
                groups.put(game.gameId() + "/" + zone, notPlaced(players, placed))));
        games.forEach(game -> groups.put(game.gameId() + "/dead", notPlaced(game.dead(), placed)));
        groups.values().removeIf(Set::isEmpty);
        return new VoicePlan(rooms, groups);
    }

    private static Set<String> notPlaced(Set<String> players, Set<String> placed) {
        Set<String> result = new LinkedHashSet<>();
        for (String player : players) {
            if (placed.add(player)) {
                result.add(player);
            }
        }
        return result;
    }
}
