package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Corpse;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.GameUpdate;

import java.util.List;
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

    Optional<Player> player(PlayerId playerId);

    /**
     * @return the current place of a living player (empty for a dead or unknown player)
     */
    Optional<String> positionOf(PlayerId playerId);

    /**
     * @return the places where exactly {@code occupancy} living players stand, in map order
     */
    List<String> placesWithOccupancy(int occupancy);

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
}
