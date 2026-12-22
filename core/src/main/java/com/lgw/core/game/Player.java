package com.lgw.core.game;

import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.role.Ability;
import com.lgw.core.role.Role;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A player of a running game. Mutable: it is owned and confined to the thread of its game.
 *
 * <p>The role is given once at the start; the team and the speed start as the base team and the
 * default speed of the role but are kept apart from it, as they may change during the game. The speed
 * is the number of moves the player may make during each phase. The player also remembers when they
 * used each ability and when they moved, so that the usage limits of their role and their speed can be
 * enforced. An ability of the role may be revoked during the game (e.g. the village idiot loses the vote).
 */
public final class Player {

    private final PlayerId id;
    private final Role role;
    private Team team;
    private int speed;
    private boolean alive = true;
    private final Map<Ability, List<GameTime>> abilityUses = new EnumMap<>(Ability.class);
    private final Map<GameTime, Integer> moves = new HashMap<>();
    private final Set<Ability> revoked = EnumSet.noneOf(Ability.class);

    public Player(PlayerId id, Role role) {
        this.id = Objects.requireNonNull(id, "id");
        this.role = Objects.requireNonNull(role, "role");
        this.team = role.baseTeam();
        this.speed = role.defaultSpeed();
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

    /**
     * @return the number of moves the player may make during each phase (initially the default speed
     *         of the role)
     */
    public int speed() {
        return speed;
    }

    /**
     * Adds {@code delta} (possibly negative) to the speed.
     *
     * @throws IllegalArgumentException if the speed would become negative
     */
    public void changeSpeed(int delta) {
        int newSpeed = Math.addExact(speed, delta);
        if (newSpeed < 0) {
            throw new IllegalArgumentException("speed of player " + id + " cannot become negative: " + newSpeed);
        }
        speed = newSpeed;
    }

    /**
     * @return how many times the player moved during the given phase
     */
    public int movesDuring(GameTime time) {
        return moves.getOrDefault(Objects.requireNonNull(time, "time"), 0);
    }

    /**
     * Remembers that the player moved during the given phase.
     */
    public void recordMove(GameTime time) {
        moves.merge(Objects.requireNonNull(time, "time"), 1, Integer::sum);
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
     * Brings the player back to life.
     *
     * @throws IllegalStateException if the player is alive
     */
    public void revive() {
        if (alive) {
            throw new IllegalStateException("player " + id + " is alive");
        }
        alive = true;
    }

    /**
     * @return whether the role of the player grants the ability and it was not revoked
     */
    public boolean hasAbility(Ability ability) {
        return role.has(ability) && !revoked.contains(ability);
    }

    /**
     * @return whether the ability was revoked
     */
    public boolean isRevoked(Ability ability) {
        return revoked.contains(Objects.requireNonNull(ability, "ability"));
    }

    /**
     * Takes an ability of the role away from the player for the rest of the game.
     */
    public void revoke(Ability ability) {
        revoked.add(Objects.requireNonNull(ability, "ability"));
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
        return "Player[" + id + ", " + role.name() + ", " + team + ", speed " + speed + (alive ? ", alive" : ", dead") + "]";
    }
}
