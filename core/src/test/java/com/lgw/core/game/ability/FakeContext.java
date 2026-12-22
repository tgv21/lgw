package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A hand-made {@link AbilityContext}: players, positions and phase set by the test, and a record of
 * what the abilities did.
 */
final class FakeContext implements AbilityContext {

    Phase phase = Phase.DAY;
    int day = 2;
    final Map<PlayerId, Player> players = new LinkedHashMap<>();
    final Map<PlayerId, String> positions = new HashMap<>();
    final List<String> places = new ArrayList<>();
    final Map<PlayerId, PlayerId> votes = new HashMap<>();
    final Set<List<PlayerId>> marks = new HashSet<>();
    final Map<PlayerId, PlayerId> protections = new HashMap<>();
    final Map<PlayerId, PlayerId> protectedTheDayBefore = new HashMap<>();

    Player add(Player player, String place) {
        players.put(player.id(), player);
        positions.put(player.id(), place);
        if (!places.contains(place)) {
            places.add(place);
        }
        return player;
    }

    @Override
    public Phase phase() {
        return phase;
    }

    @Override
    public int day() {
        return day;
    }

    @Override
    public Optional<Player> player(PlayerId playerId) {
        return Optional.ofNullable(players.get(playerId));
    }

    @Override
    public Optional<String> positionOf(PlayerId playerId) {
        Player player = players.get(playerId);
        return player == null || !player.isAlive() ? Optional.empty() : Optional.ofNullable(positions.get(playerId));
    }

    @Override
    public List<String> placesWithOccupancy(int occupancy) {
        return places.stream()
                .filter(place -> players.keySet().stream()
                        .filter(id -> place.equals(positionOf(id).orElse(null))).count() == occupancy)
                .toList();
    }

    @Override
    public void castVote(PlayerId voter, PlayerId target) {
        votes.put(voter, target);
    }

    @Override
    public boolean mark(PlayerId marker, PlayerId target) {
        return marks.add(List.of(marker, target));
    }

    @Override
    public void protect(PlayerId protector, PlayerId target) {
        protections.put(protector, target);
    }

    @Override
    public Optional<PlayerId> protectedTheDayBefore(PlayerId protector) {
        return Optional.ofNullable(protectedTheDayBefore.get(protector));
    }
}
