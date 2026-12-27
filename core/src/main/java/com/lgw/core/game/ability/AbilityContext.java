package com.lgw.core.game.ability;

import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Corpse;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.GameUpdate;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What an ability may read and change in its game. Implemented by the game, which stays the only owner
 * of its state: an ability never keeps a reference to it after use.
 */
public interface AbilityContext {

    Phase phase();

    /**
     * @return number of the current day (1 for the first day and the night after it)
     */
    int day();

    /**
     * @return the current moment of the day/night cycle
     */
    default GameTime time() {
        return new GameTime(day(), phase());
    }

    Optional<Player> player(PlayerId playerId);

    /**
     * @return the living players standing on a place, in player order
     */
    List<PlayerId> playersOn(String place);

    /**
     * @return the current place of a living player (empty for a dead or unknown player)
     */
    Optional<String> positionOf(PlayerId playerId);

    /**
     * @return the places where exactly {@code occupancy} living players stand, in map order
     */
    List<String> placesWithOccupancy(int occupancy);

    /**
     * @return the number of living players on every place (0 included), in map order
     */
    Map<String, Integer> occupancies();

    /**
     * Records a secret ballot of the current day, replacing the previous one of the voter.
     */
    void castVote(PlayerId voter, PlayerId target);

    /**
     * Records a mark of the current night.
     *
     * @return {@code false} if the marker had already marked this player
     */
    boolean mark(PlayerId marker, PlayerId target);

    /**
     * Protects a player from the werewolves until the end of the next night.
     */
    void protect(PlayerId protector, PlayerId target);

    /**
     * @return the player the protector protected the day before the current one, empty if none
     */
    Optional<PlayerId> protectedTheDayBefore(PlayerId protector);

    /**
     * @return whether no more player can enter the place
     */
    boolean isFull(String place);

    /**
     * Moves a living player to a random place that is not full, other than theirs, adjacent or not. It is not
     * one of their moves: neither their speed nor their cooldown is touched.
     *
     * @return where they are now, empty (and nothing changes) if every other place is full
     */
    Optional<String> teleport(PlayerId player);

    /**
     * Kills a living player at once (they leave a corpse if the cause leaves one).
     *
     * @return the updates of the death
     */
    List<GameUpdate> kill(PlayerId killer, PlayerId victim, DeathCause cause);

    /**
     * @return the corpse a dead player left, if it still lies on the map
     */
    Optional<Corpse> corpseOf(PlayerId player);

    /**
     * Brings a dead player back to life on the place of their corpse, which disappears. The caller has
     * checked that the corpse exists and that its place is not full.
     *
     * @return the update of the revival
     */
    GameUpdate revive(PlayerId reviver, PlayerId player);

    /**
     * Schedules a death for the end of the current night: the victim dies then if both the killer and the
     * victim are still alive. Replaces the previous death scheduled by the same killer.
     */
    void scheduleDawnKill(PlayerId killer, PlayerId victim, DeathCause cause);

    /**
     * Arms an infection: when the current night ends, if the infector is still alive, the victim of the
     * werewolves is infected instead of killed.
     */
    void armInfection(PlayerId infector);

    /**
     * @return when a dead player died, empty for a living (or unknown) player
     */
    Optional<GameTime> deathTimeOf(PlayerId player);

    /**
     * Forms a new couple of two living players who are in no couple: they become its lovers. The
     * matchmaker then joins it, unless they already are in a couple (e.g. they chose themselves).
     *
     * @return the updates of the formation
     */
    List<GameUpdate> formCouple(PlayerId matchmaker, PlayerId firstLover, PlayerId secondLover);
}
