package com.lgw.core.map;

import com.lgw.core.domain.PlayerId;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Where every living player stands on the map of a running game.
 *
 * <p>Low-level state: it guarantees that positions are existing places and that capacities are
 * respected; game rules (adjacency, cooldown...) are checked by the game. Mutable, not thread-safe:
 * owned by the game thread.
 */
public final class MapState {

    private final MapGraph graph;
    private final Map<PlayerId, String> positions = new LinkedHashMap<>();
    private final Map<String, Integer> occupancy = new HashMap<>();
    /** Seats every place gained since the start, on top of its capacity on the map. */
    private int extraCapacity;

    /**
     * @param initialPositions place of every player at the start
     * @throws IllegalArgumentException if a place is unknown or over capacity
     */
    public MapState(MapGraph graph, Map<PlayerId, String> initialPositions) {
        this.graph = Objects.requireNonNull(graph, "graph");
        initialPositions.forEach(this::place);
    }

    private void place(PlayerId player, String node) {
        Objects.requireNonNull(player, "player");
        if (!graph.contains(node)) {
            throw new IllegalArgumentException("unknown place: " + node);
        }
        if (isFull(node)) {
            throw new IllegalArgumentException("place " + node + " is full");
        }
        positions.put(player, node);
        occupancy.merge(node, 1, Integer::sum);
    }

    public MapGraph graph() {
        return graph;
    }

    public Optional<String> positionOf(PlayerId player) {
        return Optional.ofNullable(positions.get(player));
    }

    /**
     * @return number of players currently on the place
     */
    public int occupancy(String node) {
        return occupancy.getOrDefault(node, 0);
    }

    /**
     * @return whether no more player can enter the place (unknown places are considered full)
     */
    public boolean isFull(String node) {
        return graph.node(node).map(n -> occupancy(node) >= n.capacity() + extraCapacity).orElse(true);
    }

    /**
     * Every place can hold one more player from now on.
     *
     * @return how many seats every place gained since the start
     */
    public int enlarge() {
        return ++extraCapacity;
    }

    /**
     * Moves a player already on the map to another place.
     *
     * @throws IllegalStateException    if the player is not on the map
     * @throws IllegalArgumentException if the destination is unknown or full
     */
    public void move(PlayerId player, String destination) {
        String from = positions.get(player);
        if (from == null) {
            throw new IllegalStateException("player " + player + " is not on the map");
        }
        if (isFull(destination)) {
            throw new IllegalArgumentException("place " + destination + " is unknown or full");
        }
        remove(player);
        place(player, destination);
    }

    /**
     * Puts a player who is not on the map on a place (e.g. when they come back to life).
     *
     * @throws IllegalStateException    if the player is already on the map
     * @throws IllegalArgumentException if the place is unknown or full
     */
    public void add(PlayerId player, String node) {
        if (positions.containsKey(Objects.requireNonNull(player, "player"))) {
            throw new IllegalStateException("player " + player + " is already on the map");
        }
        place(player, node);
    }

    /**
     * Takes a player off the map (e.g. when they die). Does nothing if they are not on it.
     */
    public void remove(PlayerId player) {
        String node = positions.remove(player);
        if (node != null) {
            occupancy.merge(node, -1, Integer::sum);
        }
    }

    /**
     * @return a snapshot of the positions, in placement order
     */
    public Map<PlayerId, String> positions() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(positions));
    }
}
