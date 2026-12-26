package com.lgw.core.game;

import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.role.Ability;
import com.lgw.core.role.AbilityGrant;
import com.lgw.core.role.AbilityPackage;
import com.lgw.core.role.Role;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A player of a running game. Mutable: it is owned and confined to the thread of its game.
 *
 * <p>The role is given once at the start; the team and the speed start as the base team and the
 * default speed of the role but are kept apart from it, as they may change during the game. The speed
 * is the number of moves the player may make during each phase. The player also remembers when they
 * used each ability and when they moved, so that the usage limits of their role and their speed can be
 * enforced. An ability of the role may be revoked during the game (e.g. the village idiot loses the vote),
 * and a player may gain abilities the role does not grant, alone or as a whole {@link AbilityPackage}.
 *
 * <p>What a player <em>is</em> ({@link #is}) is not the team they play for ({@link #team()}): the white
 * werewolf is a werewolf in the {@link Team#SOLO} team.
 *
 * <p>A member of a {@link Couple} is in the {@link Team#COUPLE} team: the team they are supposed to have
 * (their own team) is kept apart, may still change (e.g. infected), and is their team again once they
 * leave the couple. A player who was infected stays known as such, even if they come back to life.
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
    private final List<AbilityGrant> gained = new ArrayList<>();
    private final Set<AbilityPackage> gainedPackages = EnumSet.noneOf(AbilityPackage.class);
    private final Set<Ability> speedBonuses = EnumSet.noneOf(Ability.class);
    private Couple couple;
    private boolean infected;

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
     * @return the current team: {@link Team#COUPLE} while the player is in a couple, otherwise their own
     *         team (initially the base team of the role)
     */
    public Team team() {
        return couple != null ? Team.COUPLE : team;
    }

    /**
     * @return the team of the player outside any couple (initially the base team of the role)
     */
    public Team ownTeam() {
        return team;
    }

    /**
     * Changes the own team of the player: their team, unless they are in a couple (then the team they get
     * back when they leave it).
     *
     * @throws IllegalArgumentException for {@link Team#COUPLE}: a player joins a couple instead
     */
    public void changeTeam(Team newTeam) {
        Objects.requireNonNull(newTeam, "newTeam");
        if (newTeam == Team.COUPLE) {
            throw new IllegalArgumentException("a player joins a couple instead of changing to the COUPLE team");
        }
        this.team = newTeam;
    }

    /**
     * @return whether the player was infected (they joined the werewolves during the game)
     */
    public boolean isInfected() {
        return infected;
    }

    /**
     * Records that the player was infected. Their team is changed apart ({@link #changeTeam}).
     */
    public void markInfected() {
        infected = true;
    }

    /**
     * @return the couple of the player (a broken one for a dead lover), empty if none
     */
    public Optional<Couple> couple() {
        return Optional.ofNullable(couple);
    }

    /**
     * Puts the player in a couple: their team becomes {@link Team#COUPLE}.
     *
     * @throws IllegalStateException if the player is already in a couple
     */
    public void enterCouple(Couple newCouple) {
        Objects.requireNonNull(newCouple, "newCouple");
        if (couple != null) {
            throw new IllegalStateException("player " + id + " is already in couple " + couple.number());
        }
        couple = newCouple;
    }

    /**
     * Takes the player out of their couple: they are back in their own team.
     */
    public void leaveCouple() {
        couple = null;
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
     * @return whether the role of the player grants the ability, or the player gained it, and it was not
     *         revoked
     */
    public boolean hasAbility(Ability ability) {
        return grant(ability).isPresent() && !revoked.contains(ability);
    }

    /**
     * @return how the player holds the ability (from their role, or gained during the game), empty if they
     *         do not, revoked or not
     */
    public Optional<AbilityGrant> grant(Ability ability) {
        Optional<AbilityGrant> fromRole = role.grant(ability);
        return fromRole.isPresent()
                ? fromRole
                : gained.stream().filter(grant -> grant.ability() == ability).findFirst();
    }

    /**
     * @return the abilities of the role, then the gained ones, revoked or not
     */
    public List<AbilityGrant> abilities() {
        List<AbilityGrant> abilities = new ArrayList<>(role.abilities());
        abilities.addAll(gained);
        return List.copyOf(abilities);
    }

    /**
     * Gives the player an ability their role does not grant, for the rest of the game.
     *
     * @return {@code false} if the player already holds the ability (it is not changed)
     */
    public boolean gain(AbilityGrant grant) {
        Objects.requireNonNull(grant, "grant");
        if (grant(grant.ability()).isPresent()) {
            return false;
        }
        gained.add(grant);
        return true;
    }

    /**
     * @return whether the player is what the package describes (e.g. a werewolf), through their role or
     *         since they gained it, whatever their team
     */
    public boolean is(AbilityPackage kind) {
        Objects.requireNonNull(kind, "kind");
        return role.packages().contains(kind) || gainedPackages.contains(kind);
    }

    /**
     * Makes the player what the package describes for the rest of the game: they gain each of its abilities
     * they do not hold yet. Their team is changed apart ({@link #changeTeam}).
     *
     * @return {@code false} if the player already was (nothing changes)
     */
    public boolean gain(AbilityPackage kind) {
        if (is(kind)) {
            return false;
        }
        gainedPackages.add(kind);
        kind.abilities().forEach(this::gain);
        return true;
    }

    /**
     * Records that an ability currently raises the speed, so that a temporary bonus is applied, and
     * removed, only once.
     *
     * @return {@code false} if the bonus was already applied
     */
    public boolean addSpeedBonus(Ability source) {
        return speedBonuses.add(Objects.requireNonNull(source, "source"));
    }

    /**
     * @return {@code false} if the bonus was not applied
     */
    public boolean removeSpeedBonus(Ability source) {
        return speedBonuses.remove(Objects.requireNonNull(source, "source"));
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
        return "Player[" + id + ", " + role.name() + ", " + team() + ", speed " + speed + (alive ? ", alive" : ", dead") + "]";
    }
}
