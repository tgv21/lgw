package com.lgw.backend.core.protocol;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.util.List;
import java.util.Map;

/**
 * A message the backend sends to the core. Mirrors {@code IncomingMessage} of the core
 * (see {@code core/README.md}, "Backend → core").
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = CoreCommand.CreateGame.class, name = "CREATE_GAME"),
        @JsonSubTypes.Type(value = CoreCommand.KillPlayer.class, name = "KILL_PLAYER"),
        @JsonSubTypes.Type(value = CoreCommand.MovePlayer.class, name = "MOVE_PLAYER"),
        @JsonSubTypes.Type(value = CoreCommand.UseAbility.class, name = "USE_ABILITY"),
        @JsonSubTypes.Type(value = CoreCommand.SendCoupleMessage.class, name = "SEND_COUPLE_MESSAGE"),
        @JsonSubTypes.Type(value = CoreCommand.SkipPhase.class, name = "SKIP_PHASE"),
        @JsonSubTypes.Type(value = CoreCommand.BreakTie.class, name = "BREAK_TIE"),
        @JsonSubTypes.Type(value = CoreCommand.NameSuccessor.class, name = "NAME_SUCCESSOR"),
        @JsonSubTypes.Type(value = CoreCommand.RemoveCorpse.class, name = "REMOVE_CORPSE"),
        @JsonSubTypes.Type(value = CoreCommand.ListMaps.class, name = "LIST_MAPS"),
        @JsonSubTypes.Type(value = CoreCommand.GetMap.class, name = "GET_MAP"),
        @JsonSubTypes.Type(value = CoreCommand.ListRoles.class, name = "LIST_ROLES"),
        @JsonSubTypes.Type(value = CoreCommand.GetMarks.class, name = "GET_MARKS"),
        @JsonSubTypes.Type(value = CoreCommand.ListGames.class, name = "LIST_GAMES")
})
public sealed interface CoreCommand {

    /**
     * {@code CREATE_GAME}: sends a game configuration; the core validates it and, if legal, starts the game.
     * Answered by {@link CoreEvent.GameCreated} or {@link CoreEvent.GameRejected}.
     *
     * @param gameId               unique id of the game
     * @param map                  name of the map set to play on
     * @param players              unique ids of the players
     * @param roles                number of players per role name, e.g. {@code {"villager": 3, "werewolf": 2}}
     * @param phaseDurationSeconds duration of a day and of a night, in seconds (strictly positive)
     * @param moveCooldownSeconds  minimum time between two moves of a player, in seconds (from 1 to
     *                             {@code phaseDurationSeconds})
     * @param randomCouple         whether two players drawn at random are lovers from the start, without a cupid
     */
    record CreateGame(String gameId, String map, List<String> players, Map<String, Integer> roles,
                      int phaseDurationSeconds, int moveCooldownSeconds, boolean randomCouple) implements CoreCommand {

        /** Without a random couple. */
        public CreateGame(String gameId, String map, List<String> players, Map<String, Integer> roles,
                          int phaseDurationSeconds, int moveCooldownSeconds) {
            this(gameId, map, players, roles, phaseDurationSeconds, moveCooldownSeconds, false);
        }
    }

    /**
     * {@code KILL_PLAYER}: administration command, the referee eliminates a player whatever the phase.
     * Answered by {@link CoreEvent.PlayerKilled} (without killer) or {@link CoreEvent.EventRejected}.
     */
    record KillPlayer(String gameId, String target) implements CoreCommand {
    }

    /**
     * {@code USE_ABILITY}: a player uses an ability of their role, e.g. {@code MARK} or {@code VOTE}.
     * Answered by the outcome ({@link CoreEvent.PlayerMarked} for {@code MARK}, {@link CoreEvent.VoteCast} for
     * {@code VOTE}) or {@link CoreEvent.EventRejected}.
     *
     * @param target       targeted player, if the ability needs one
     * @param secondTarget second targeted player ({@code PAIR}: the second lover), otherwise {@code null}
     * @param role         role name ({@code GUESS}), otherwise {@code null}
     * @param place        place of the map ({@code TELEPORT}), otherwise {@code null}
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record UseAbility(String gameId, String playerId, String ability, String target, String secondTarget, String role,
                      String place) implements CoreCommand {

        /** With one target at most. */
        public UseAbility(String gameId, String playerId, String ability, String target) {
            this(gameId, playerId, ability, target, null, null, null);
        }

        /** Without a place. */
        public UseAbility(String gameId, String playerId, String ability, String target, String secondTarget,
                          String role) {
            this(gameId, playerId, ability, target, secondTarget, role, null);
        }
    }

    /**
     * {@code SEND_COUPLE_MESSAGE}: a living lover writes to the other one (at most 500 characters).
     * Answered by {@link CoreEvent.CoupleMessage} or {@link CoreEvent.EventRejected}.
     */
    record SendCoupleMessage(String gameId, String playerId, String text) implements CoreCommand {
    }

    /**
     * {@code SKIP_PHASE}: a living player votes to skip the rest of the current phase ({@code skip}), or withdraws
     * their vote. Answered by {@link CoreEvent.PhaseSkipVoted} or {@link CoreEvent.EventRejected}.
     */
    record SkipPhase(String gameId, String playerId, boolean skip) implements CoreCommand {
    }

    /**
     * {@code BREAK_TIE}: the mayor chooses who is eliminated among the most voted players of a tied vote.
     * Answered by {@link CoreEvent.VoteResult} or {@link CoreEvent.EventRejected}.
     */
    record BreakTie(String gameId, String playerId, String target) implements CoreCommand {
    }

    /**
     * {@code NAME_SUCCESSOR}: the dead mayor, once their corpse is gone, makes {@code target} the new mayor.
     * Answered by {@link CoreEvent.MayorNamed} or {@link CoreEvent.EventRejected}.
     */
    record NameSuccessor(String gameId, String playerId, String target) implements CoreCommand {
    }

    /**
     * {@code REMOVE_CORPSE}: the corpse of {@code playerId} was reported, the core takes it away too.
     * Answered by {@link CoreEvent.CorpseRemoved} or {@link CoreEvent.EventRejected}.
     */
    record RemoveCorpse(String gameId, String playerId) implements CoreCommand {
    }

    /**
     * {@code MOVE_PLAYER}: a player moves to an adjacent place.
     * Answered by {@link CoreEvent.PlayerMoved} or {@link CoreEvent.EventRejected}.
     */
    record MovePlayer(String gameId, String playerId, String destination) implements CoreCommand {
    }

    /** {@code LIST_MAPS}: asks for the map sets. Answered by {@link CoreEvent.MapList}. */
    record ListMaps() implements CoreCommand {
    }

    /**
     * {@code GET_MAP}: asks for the full description of a map set.
     * Answered by {@link CoreEvent.MapDetails} or {@link CoreEvent.MapNotFound}.
     */
    record GetMap(String map) implements CoreCommand {
    }

    /** {@code LIST_GAMES}: asks which games are running. Answered by {@link CoreEvent.GameList}. */
    record ListGames() implements CoreCommand {
    }

    /** {@code LIST_ROLES}: asks for the roles the core knows. Answered by {@link CoreEvent.RoleList}. */
    record ListRoles() implements CoreCommand {
    }

    /**
     * {@code GET_MARKS}: asks for the current marks of the werewolves in a game. The core answers once every
     * message sent before it for this game is handled, by {@link CoreEvent.Marks} or
     * {@link CoreEvent.QueryRejected}.
     */
    record GetMarks(String gameId) implements CoreCommand {
    }
}
