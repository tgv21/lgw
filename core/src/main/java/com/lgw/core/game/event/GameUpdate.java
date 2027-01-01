package com.lgw.core.game.event;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.role.Ability;

import java.time.Duration;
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
     * @param killer the player whose ability killed them, {@code null} when no single player killed them
     *               (administration kill, werewolves, vote, love); the assassin for {@code ASSASSIN}, the hunter
     *               for {@code HUNTER}, Kira for {@code KIRA}, the white werewolf for {@code WHITE_WEREWOLF}
     * @param cause    why the player died
     * @param infected whether the dead player had been infected (joined the werewolves during the game)
     */
    record PlayerKilled(PlayerId player, PlayerId killer, DeathCause cause, boolean infected) implements GameUpdate {

        public PlayerKilled {
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(cause, "cause");
        }

        /**
         * The death of a player who was never infected.
         */
        public PlayerKilled(PlayerId player, PlayerId killer, DeathCause cause) {
            this(player, killer, cause, false);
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
     * A player voted to skip the current phase, or withdrew their vote. Anonymous: only the voter may be told it was
     * them.
     *
     * @param player the voter
     * @param skip   whether they now want to skip the phase
     */
    record PhaseSkipVoted(PlayerId player, boolean skip) implements GameUpdate {

        public PhaseSkipVoted {
            Objects.requireNonNull(player, "player");
        }
    }

    /**
     * End of the election of the mayor, when day 1 ends. Public.
     *
     * @param votes number of votes for each player who got at least one
     * @param mayor the elected player, {@code null} if nobody voted
     */
    record MayorElected(Map<PlayerId, Integer> votes, PlayerId mayor) implements GameUpdate {

        public MayorElected {
            votes = Collections.unmodifiableMap(new LinkedHashMap<>(votes));
        }
    }

    /**
     * The vote of the day is tied: the day goes on, for a short time, until the mayor chooses who is eliminated. Public.
     *
     * @param mayor    who chooses
     * @param tied     the most voted players
     * @param duration time left to choose; nobody is eliminated without a choice
     */
    record TieBreakStarted(PlayerId mayor, List<PlayerId> tied, Duration duration) implements GameUpdate {

        public TieBreakStarted {
            Objects.requireNonNull(mayor, "mayor");
            Objects.requireNonNull(duration, "duration");
            tied = List.copyOf(tied);
        }
    }

    /**
     * The mayor is dead and their corpse is gone: they may name their successor. Private to them.
     *
     * @param mayor    the dead mayor
     * @param duration time left to choose; the successor is then drawn at random
     */
    record SuccessionOpened(PlayerId mayor, Duration duration) implements GameUpdate {

        public SuccessionOpened {
            Objects.requireNonNull(mayor, "mayor");
            Objects.requireNonNull(duration, "duration");
        }
    }

    /**
     * The dead mayor has a successor. Public.
     *
     * @param previous the dead mayor
     * @param mayor    the new mayor
     * @param random   whether they were drawn at random, for want of a choice in time
     */
    record MayorNamed(PlayerId previous, PlayerId mayor, boolean random) implements GameUpdate {

        public MayorNamed {
            Objects.requireNonNull(previous, "previous");
            Objects.requireNonNull(mayor, "mayor");
        }
    }

    /**
     * Every place of the map can hold one more player. Public.
     *
     * @param extraCapacity how many seats every place gained since the start of the game
     */
    record PlacesEnlarged(int extraCapacity) implements GameUpdate {
    }

    /**
     * A trickster werewolf sent a player to a random place. Private to the teleported player; the trickster
     * only learns that it worked ({@link PlaceScattered}).
     *
     * @param trickster the player who used {@code TELEPORT}
     * @param player    the teleported player
     * @param from      the place they left
     * @param to        the place they are now on
     */
    record PlayerTeleported(PlayerId trickster, PlayerId player, String from, String to) implements GameUpdate {

        public PlayerTeleported {
            Objects.requireNonNull(trickster, "trickster");
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
        }
    }

    /**
     * A trickster werewolf emptied a place, after the {@link PlayerTeleported} of everybody who left it (nobody, if it
     * was empty). Private to the trickster, who is not told whom it moved.
     *
     * @param trickster the player who used {@code TELEPORT}
     * @param place     the chosen place
     */
    record PlaceScattered(PlayerId trickster, String place) implements GameUpdate {

        public PlaceScattered {
            Objects.requireNonNull(trickster, "trickster");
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
     * How many living players stand on each place, at the time of the request. Private to the player who
     * used {@code COUNT_PLAYERS}.
     *
     * @param player the player who asked
     * @param counts number of living players on every place (0 included), in map order
     */
    record PlayersCounted(PlayerId player, Map<String, Integer> counts) implements GameUpdate {

        public PlayersCounted {
            Objects.requireNonNull(player, "player");
            counts = Collections.unmodifiableMap(new LinkedHashMap<>(counts));
        }
    }

    /**
     * End of the vote of a day.
     *
     * @param day        number of the day that ends
     * @param votes      number of votes against each player who got at least one
     * @param eliminated the most voted player, or the one the mayor chose on a tie; {@code null} if nobody voted, or on
     *                   a tie the mayor did not break
     */
    record VoteResult(int day, Map<PlayerId, Integer> votes, PlayerId eliminated) implements GameUpdate {

        public VoteResult {
            // Keeps the order of the players (Map.copyOf would not).
            votes = Collections.unmodifiableMap(new LinkedHashMap<>(votes));
        }
    }
    /**
     * A player who just died may still use an ability (e.g. the hunter may {@code SHOOT}). Private to
     * that player.
     *
     * @param player  the dead player
     * @param ability the ability they may use
     */
    record DeathAbilityAvailable(PlayerId player, Ability ability) implements GameUpdate {

        public DeathAbilityAvailable {
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(ability, "ability");
        }
    }

    /**
     * At the end of a night, how many werewolves marked a player ({@code SENSE_MARKS}). Private to that
     * player.
     *
     * @param player the marked (or not) player
     * @param marks  number of living werewolves who marked them, zero or more
     */
    record MarksCounted(PlayerId player, int marks) implements GameUpdate {

        public MarksCounted {
            Objects.requireNonNull(player, "player");
        }
    }

    /**
     * When a day starts, the number of werewolves around a bear tamer ({@code GROWL}). Public.
     *
     * @param tamer      the bear tamer
     * @param place      where the bear tamer stands
     * @param werewolves number of living werewolves on that place (whoever marks, the tamer included if infected)
     */
    record BearGrowled(PlayerId tamer, String place, int werewolves) implements GameUpdate {

        public BearGrowled {
            Objects.requireNonNull(tamer, "tamer");
            Objects.requireNonNull(place, "place");
        }
    }

    /**
     * A player became one of the two lovers of a new couple. Private to that lover.
     *
     * @param couple  number of the couple in the game (from 1)
     * @param lover   the lover told
     * @param partner the other lover of the couple
     */
    record CoupleFormed(int couple, PlayerId lover, PlayerId partner) implements GameUpdate {

        public CoupleFormed {
            Objects.requireNonNull(lover, "lover");
            Objects.requireNonNull(partner, "partner");
        }
    }

    /**
     * A player who is not one of its lovers joined a couple (e.g. the cupid who formed it). Private to
     * that player.
     *
     * @param couple number of the couple in the game
     * @param member the player who joined
     * @param lovers the two lovers of the couple
     */
    record CoupleJoined(int couple, PlayerId member, List<PlayerId> lovers) implements GameUpdate {

        public CoupleJoined {
            Objects.requireNonNull(member, "member");
            lovers = List.copyOf(lovers);
        }
    }

    /**
     * The lovers of a couple died: a member of the couple (each of them, lovers included, dead or alive) is
     * back in their own team. Private to that player.
     *
     * @param couple number of the broken couple
     * @param member the player released
     * @param team   their team from now on
     */
    record CoupleLeft(int couple, PlayerId member, Team team) implements GameUpdate {

        public CoupleLeft {
            Objects.requireNonNull(member, "member");
            Objects.requireNonNull(team, "team");
        }
    }

    /**
     * A message on the chat of a couple, from one lover to the other. Private to both lovers.
     *
     * @param couple    number of the couple
     * @param sender    the lover who wrote it
     * @param recipient the other lover
     * @param text      the message
     */
    record CoupleMessage(int couple, PlayerId sender, PlayerId recipient, String text) implements GameUpdate {

        public CoupleMessage {
            Objects.requireNonNull(sender, "sender");
            Objects.requireNonNull(recipient, "recipient");
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * Kira made a guess for the night (whether it is right is only known at dawn). Private to Kira.
     *
     * @param guesser Kira
     * @param target  the player whose role was guessed
     * @param role    the guessed role name
     */
    record RoleGuessed(PlayerId guesser, PlayerId target, String role) implements GameUpdate {

        public RoleGuessed {
            Objects.requireNonNull(guesser, "guesser");
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(role, "role");
        }
    }

    /**
     * The white werewolf chose the player they devour at dawn. Private to the white werewolf.
     *
     * @param hunter the white werewolf
     * @param prey   the player who dies at dawn
     */
    record PreyChosen(PlayerId hunter, PlayerId prey) implements GameUpdate {

        public PreyChosen {
            Objects.requireNonNull(hunter, "hunter");
            Objects.requireNonNull(prey, "prey");
        }
    }

    /**
     * The infect father armed the infection of this night. Private to the infect father.
     *
     * @param infector the infect father
     */
    record InfectionArmed(PlayerId infector) implements GameUpdate {

        public InfectionArmed {
            Objects.requireNonNull(infector, "infector");
        }
    }

    /**
     * The victim of the werewolves was infected instead of killed: they joined the werewolves. Private
     * to the infected player.
     *
     * @param player the infected player
     */
    record PlayerInfected(PlayerId player) implements GameUpdate {

        public PlayerInfected {
            Objects.requireNonNull(player, "player");
        }
    }

    /**
     * Someone was infected this night, without saying who. Public.
     */
    record InfectionAnnounced() implements GameUpdate {
    }
}
