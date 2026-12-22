package com.lgw.core.game.event;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A change of the game state, caused by an accepted event or by time (day/night cycle).
 */
public sealed interface GameUpdate {

    /**
     * The player died and left the map.
     *
     * @param player the dead player
     * @param killer the player whose ability killed them, {@code null} when no single player killed them (administration kill, werewolves, vote); the assassin for {@code ASSASSIN}
     * @param cause  why the player died
     */
    record PlayerKilled(PlayerId player, PlayerId killer, DeathCause cause) implements GameUpdate {

        public PlayerKilled {
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(cause, "cause");
        }
    }

    /**
     * A dead player left a corpse on the place where they died. Public.
     *
     * @param player the dead player
     * @param place  where the corpse lies
     */
    record CorpseAppeared(PlayerId player, String place) implements GameUpdate {

        public CorpseAppeared {
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(place, "place");
        }
    }

    /**
     * A corpse disappeared, one day after the death. Public.
     *
     * @param player the dead player
     * @param place  where the corpse lay
     */
    record CorpseRemoved(PlayerId player, String place) implements GameUpdate {

        public CorpseRemoved {
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(place, "place");
        }
    }

    /**
     * A dead player came back to life where their corpse lay (their corpse is gone). Public.
     *
     * @param reviver the player who used {@code RESURRECT}
     * @param player  the player back to life
     * @param place   where they stand
     */
    record PlayerRevived(PlayerId reviver, PlayerId player, String place) implements GameUpdate {

        public PlayerRevived {
            Objects.requireNonNull(reviver, "reviver");
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(place, "place");
        }
    }

    /** The player went from one place to an adjacent one. */
    record PlayerMoved(PlayerId player, String from, String to) implements GameUpdate {
    }

    /**
     * Day became night or night became day.
     *
     * @param phase the new phase
     * @param day   number of the current day (1 for the first day and the night after it)
     */
    record PhaseChanged(Phase phase, int day) implements GameUpdate {
    }

    /**
     * A werewolf marked a player for the night.
     *
     * @param marker the werewolf
     * @param target the marked player
     */
    record PlayerMarked(PlayerId marker, PlayerId target) implements GameUpdate {
    }

    /**
     * A vote was accepted. Deliberately without its target: votes stay secret until the end of the day.
     *
     * @param voter the player who voted
     */
    record VoteCast(PlayerId voter) implements GameUpdate {
    }

    /**
     * A seer learned the role of a player. Private to the seer.
     *
     * @param seer   the player who used {@code SEE}
     * @param target the seen player
     * @param role   name of the role of the seen player
     */
    record RoleSeen(PlayerId seer, PlayerId target, String role) implements GameUpdate {

        public RoleSeen {
            Objects.requireNonNull(seer, "seer");
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(role, "role");
        }
    }

    /**
     * A role seen by a chatty seer, announced to every player without saying whose role it is.
     *
     * @param role name of the seen role
     */
    record RoleAnnounced(String role) implements GameUpdate {

        public RoleAnnounced {
            Objects.requireNonNull(role, "role");
        }
    }

    /**
     * A bodyguard protects a player from the werewolves of the following night. Private to the bodyguard.
     *
     * @param protector the bodyguard
     * @param target    the protected player
     */
    record PlayerProtected(PlayerId protector, PlayerId target) implements GameUpdate {

        public PlayerProtected {
            Objects.requireNonNull(protector, "protector");
            Objects.requireNonNull(target, "target");
        }
    }

    /**
     * The village voted out the village idiot, who survives but loses the vote. Public.
     *
     * @param player the village idiot
     */
    record IdiotRevealed(PlayerId player) implements GameUpdate {

        public IdiotRevealed {
            Objects.requireNonNull(player, "player");
        }
    }

    /**
     * The places where exactly one living player stands, at the time of the request. Private to the
     * player who used {@code SPOT_LONERS}.
     *
     * @param player the player who asked
     * @param places the places, in map order
     */
    record LonersSpotted(PlayerId player, List<String> places) implements GameUpdate {

        public LonersSpotted {
            Objects.requireNonNull(player, "player");
            places = List.copyOf(places);
        }
    }

    /**
     * End of the vote of a day.
     *
     * @param day        number of the day that ends
     * @param votes      number of votes against each player who got at least one
     * @param eliminated the only most voted player, {@code null} if nobody voted or on a tie
     */
    record VoteResult(int day, Map<PlayerId, Integer> votes, PlayerId eliminated) implements GameUpdate {

        public VoteResult {
            // Keeps the order of the players (Map.copyOf would not).
            votes = Collections.unmodifiableMap(new LinkedHashMap<>(votes));
        }
    }
}
