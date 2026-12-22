package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;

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
}
