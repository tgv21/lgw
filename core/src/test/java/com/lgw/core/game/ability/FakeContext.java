package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.GameTime;
import com.lgw.core.game.Corpse;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.GameUpdate;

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
    final Set<String> fullPlaces = new HashSet<>();
    final Map<PlayerId, Corpse> corpses = new HashMap<>();
    final List<List<Object>> kills = new ArrayList<>();
    final List<List<PlayerId>> revivals = new ArrayList<>();
    final List<List<Object>> dawnKills = new ArrayList<>();
    final List<PlayerId> infectors = new ArrayList<>();
    final Map<PlayerId, GameTime> deathTimes = new HashMap<>();
    final List<List<PlayerId>> couples = new ArrayList<>();

    /** Kills the player and leaves their corpse on their place. */
    void leaveCorpse(Player player) {
        player.kill();
        corpses.put(player.id(), new Corpse(player.id(), positions.get(player.id()), new GameTime(day, phase)));
    }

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
    public Map<String, Integer> occupancies() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        places.forEach(place -> counts.put(place, (int) players.keySet().stream()
                .filter(id -> place.equals(positionOf(id).orElse(null))).count()));
        return counts;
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

    @Override
    public boolean isFull(String place) {
        return fullPlaces.contains(place);
    }

    @Override
    public Optional<String> teleport(PlayerId player) {
        Optional<String> to = places.stream()
                .filter(place -> !place.equals(positions.get(player)) && !isFull(place)).findFirst();
        to.ifPresent(place -> positions.put(player, place));
        return to;
    }

    @Override
    public List<GameUpdate> kill(PlayerId killer, PlayerId victim, DeathCause cause) {
        kills.add(List.of(killer, victim, cause));
        players.get(victim).kill();
        return List.of(new GameUpdate.PlayerKilled(victim, killer, cause));
    }

    @Override
    public Optional<Corpse> corpseOf(PlayerId player) {
        return Optional.ofNullable(corpses.get(player));
    }

    @Override
    public GameUpdate revive(PlayerId reviver, PlayerId player) {
        revivals.add(List.of(reviver, player));
        Corpse corpse = corpses.remove(player);
        players.get(player).revive();
        positions.put(player, corpse.place());
        return new GameUpdate.PlayerRevived(reviver, player, corpse.place());
    }

    @Override
    public List<PlayerId> playersOn(String place) {
        return players.keySet().stream().filter(id -> place.equals(positionOf(id).orElse(null))).toList();
    }

    @Override
    public void scheduleDawnKill(PlayerId killer, PlayerId victim, DeathCause cause) {
        dawnKills.add(List.of(killer, victim, cause));
    }

    @Override
    public void armInfection(PlayerId infector) {
        infectors.add(infector);
    }

    @Override
    public Optional<GameTime> deathTimeOf(PlayerId player) {
        return Optional.ofNullable(deathTimes.get(player));
    }

    @Override
    public List<GameUpdate> formCouple(PlayerId matchmaker, PlayerId firstLover, PlayerId secondLover) {
        couples.add(List.of(matchmaker, firstLover, secondLover));
        return List.of(new GameUpdate.CoupleFormed(couples.size(), firstLover, secondLover));
    }
}
