package com.lgw.core.game;

import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.role.Ability;
import com.lgw.core.role.Role;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A player of a running game. Mutable: it is owned and confined to the thread of its game.
 *
 * <p>The role is given once at the start; the team starts as the base team of the role but is kept
 * apart from it, as it may change during the game. The player also remembers when they used each
 * ability, so that the usage limits of their role can be enforced.
 */
public final class Player {

    private final PlayerId id;
    private final Role role;
    private Team team;
    private boolean alive = true;
    private final Map<Ability, List<GameTime>> abilityUses = new EnumMap<>(Ability.class);

    public Player(PlayerId id, Role role) {
        this.id = Objects.requireNonNull(id, "id");
        this.role = Objects.requireNonNull(role, "role");
        this.team = role.baseTeam();
    }

    public PlayerId id() {
        return id;
    }

    public Role role() {
        return role;
    }

    /**
     * @return the current team (initially the base team of the role)
     */
    public Team team() {
        return team;
    }

    public void changeTeam(Team newTeam) {
        this.team = Objects.requireNonNull(newTeam, "newTeam");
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

    /**
     * @return when the player used the ability, oldest first
     */
    public List<GameTime> usesOf(Ability ability) {
        return List.copyOf(abilityUses.getOrDefault(Objects.requireNonNull(ability, "ability"), List.of()));
    }

    /**
     * Remembers that the player used the ability at the given moment.
     */
    public void recordUse(Ability ability, GameTime time) {
        Objects.requireNonNull(ability, "ability");
        Objects.requireNonNull(time, "time");
        abilityUses.computeIfAbsent(ability, unused -> new ArrayList<>()).add(time);
    }

    @Override
    public String toString() {
        return "Player[" + id + ", " + role.name() + ", " + team + (alive ? ", alive" : ", dead") + "]";
    }
}
