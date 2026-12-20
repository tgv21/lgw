package com.lgw.core.domain;

import java.util.Objects;

/**
 * A player of a running game. Mutable: it is owned and confined to the thread of its game.
 */
public final class Player {

    private final PlayerId id;
    private final Team team;
    private boolean alive = true;

    public Player(PlayerId id, Team team) {
        this.id = Objects.requireNonNull(id, "id");
        this.team = Objects.requireNonNull(team, "team");
    }

    public PlayerId id() {
        return id;
    }

    public Team team() {
        return team;
    }

    public boolean isAlive() {
        return alive;
    }

    /**
     * Marks the player as dead.
     *
     * @throws IllegalStateException if the player is already dead
     */
    public void kill() {
        if (!alive) {
            throw new IllegalStateException("player " + id + " is already dead");
        }
        alive = false;
    }

    @Override
    public String toString() {
        return "Player[" + id + ", " + team + (alive ? ", alive" : ", dead") + "]";
    }
}
