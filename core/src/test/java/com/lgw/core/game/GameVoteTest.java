package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Ability#VOTE} and the elimination at the end of each day. There is no vote on day 1, so most
 * tests start on day 2.
 */
class GameVoteTest {

    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");
    private static final PlayerId IDIOT = PlayerId.of("idiot");

    private Game game;

    /**
     * Everyone on place {@code a}, except W2 on {@code c}: votes do not depend on places. The game is
     * moved to day 2 (nobody is marked during the first night).
     */
    @BeforeEach
    void setUp() {
        game = firstDayGame();
        game.advancePhase();
        game.advancePhase();
        assertEquals(new GameTime(2, Phase.DAY), game.time());
    }

    private static Game firstDayGame() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(W2, StandardRoles.WEREWOLF);
        roles.put(IDIOT, StandardRoles.IDIOT);
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        roles.keySet().forEach(player -> positions.put(player, "a"));
        positions.put(W2, "c");
        return TestGames.game(GameId.of("g1"), roles, positions, new MutableClock());
    }

    @Test
    void thereIsNoVoteOnTheFirstDay() {
        Game firstDay = firstDayGame();

        EventOutcome outcome = firstDay.apply(new UseAbilityEvent(V1, Ability.VOTE, W1));

        assertEquals(EventOutcome.rejected("there is no VOTE on the first day"), outcome);
        assertEquals(Optional.empty(), firstDay.voteOf(V1));
        assertEquals(List.of(), firstDay.player(V1).orElseThrow().usesOf(Ability.VOTE),
                "a vote refused on the first day is not recorded as a use");
    }

    @Test
    void theFirstDayEndsWithoutVoteResult() {
        Game firstDay = firstDayGame();

        assertEquals(List.of(new GameUpdate.PhaseChanged(Phase.NIGHT, 1)), firstDay.advancePhase());
        assertTrue(firstDay.player(V1).orElseThrow().isAlive());
    }

    @Test
    void theFirstVoteDayIsTheSecondDay() {
        assertEquals(2, Game.FIRST_VOTE_DAY);
        assertTrue(vote(V1, W1).accepted());
    }

    @Test
    void theFirstDayStillChecksTheOtherRulesFirst() {
        Game firstDay = firstDayGame();

        assertEquals(EventOutcome.rejected("role idiot cannot use VOTE"),
                firstDay.apply(new UseAbilityEvent(IDIOT, Ability.VOTE, W1)));
    }

    private EventOutcome vote(PlayerId voter, PlayerId target) {
        return game.apply(new UseAbilityEvent(voter, Ability.VOTE, target));
    }

    @Test
    void anAcceptedVoteDoesNotRevealItsTarget() {
        assertEquals(EventOutcome.applied(new GameUpdate.VoteCast(V1)), vote(V1, W1));
        assertEquals(Optional.of(W1), game.voteOf(V1));
        assertEquals(Optional.empty(), game.voteOf(V2));
    }

    @Test
    void theMostVotedPlayerIsEliminatedAtTheEndOfTheDay() {
        vote(V1, W1);
        vote(V2, W1);
        vote(W1, V1);

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(List.of(
                new GameUpdate.VoteResult(2, orderedVotes(V1, 1, W1, 2), W1),
                new GameUpdate.PlayerKilled(W1, null, DeathCause.VOTE),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 2)), updates);
        assertFalse(game.player(W1).orElseThrow().isAlive());
        assertEquals(Optional.empty(), game.positionOf(W1));
    }

    @Test
    void theVotesAreGivenInPlayerOrder() {
        vote(V1, W2);
        vote(V2, V3);
        vote(V3, V2);

        GameUpdate.VoteResult result = (GameUpdate.VoteResult) game.advancePhase().getFirst();

        assertEquals(List.of(V2, V3, W2), List.copyOf(result.votes().keySet()));
    }

    @Test
    void nobodyIsEliminatedOnATie() {
        vote(V1, W1);
        vote(W1, V1);

        assertEquals(List.of(
                new GameUpdate.VoteResult(2, orderedVotes(V1, 1, W1, 1), null),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 2)), game.advancePhase());
        assertTrue(game.player(V1).orElseThrow().isAlive());
        assertTrue(game.player(W1).orElseThrow().isAlive());
    }

    @Test
    void nobodyIsEliminatedWithoutVotes() {
        assertEquals(List.of(new GameUpdate.VoteResult(2, Map.of(), null), new GameUpdate.PhaseChanged(Phase.NIGHT, 2)),
                game.advancePhase());
    }

    @Test
    void votingAgainReplacesTheVote() {
        vote(V1, W1);
        vote(V2, W1);
        vote(V1, V3);

        GameUpdate.VoteResult result = (GameUpdate.VoteResult) game.advancePhase().getFirst();

        assertEquals(orderedVotes(V3, 1, W1, 1), result.votes());
        assertEquals(Optional.empty(), Optional.ofNullable(result.eliminated()));
    }

    @Test
    void votesDoNotDependOnPlaces() {
        assertTrue(vote(V1, W2).accepted());
        assertTrue(vote(W2, V1).accepted());
    }

    @Test
    void theIdiotCannotVoteButMayBeVotedAgainst() {
        assertEquals(EventOutcome.rejected("role idiot cannot use VOTE"), vote(IDIOT, W1));

        vote(W1, IDIOT);
        game.advancePhase();

        assertFalse(game.player(IDIOT).orElseThrow().isAlive());
    }

    @Test
    void onlyDuringTheDay() {
        game.advancePhase();

        assertEquals(EventOutcome.rejected("VOTE can only be used during the day"), vote(V1, W1));
    }

    @Test
    void theVoteStartsAgainEveryDay() {
        vote(V1, W1);
        game.advancePhase();
        game.advancePhase();
        assertEquals(Optional.empty(), game.voteOf(V1), "ballots are cleared at the end of the day");

        vote(V2, V3);

        assertEquals(List.of(new GameUpdate.VoteResult(3, Map.of(V3, 1), V3),
                new GameUpdate.PlayerKilled(V3, null, DeathCause.VOTE),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 3)), game.advancePhase());
    }

    @Test
    void theVoteOfAPlayerWhoDiedDuringTheDayIsDiscarded() {
        vote(V1, W1);
        vote(V2, V3);
        vote(V3, V2);
        game.apply(new KillPlayerEvent(V1));

        GameUpdate.VoteResult result = (GameUpdate.VoteResult) game.advancePhase().getFirst();

        assertEquals(orderedVotes(V2, 1, V3, 1), result.votes());
        assertEquals(null, result.eliminated());
    }

    @Test
    void votesAgainstAPlayerWhoDiedDuringTheDayAreDiscarded() {
        vote(V1, W1);
        vote(V2, W1);
        vote(V3, V2);
        game.apply(new KillPlayerEvent(W1));

        assertEquals(new GameUpdate.VoteResult(2, Map.of(V2, 1), V2), game.advancePhase().getFirst());
        assertFalse(game.player(V2).orElseThrow().isAlive());
    }

    @Test
    void anEliminationMayEndTheGameBeforeTheNight() {
        game.apply(new KillPlayerEvent(W2));
        vote(V1, W1);

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(List.of(new GameUpdate.VoteResult(2, Map.of(W1, 1), W1),
                new GameUpdate.PlayerKilled(W1, null, DeathCause.VOTE)), updates);
        assertTrue(game.isOver());
        assertEquals(Team.VILLAGER, game.result().orElseThrow().winningTeam());
        assertEquals(Phase.DAY, game.phase(), "the night does not start once the game is over");
    }

    @Test
    void rejectsInvalidTargets() {
        assertEquals(EventOutcome.rejected("VOTE needs a target"), vote(V1, null));
        assertEquals(EventOutcome.rejected("unknown player: ghost"), vote(V1, PlayerId.of("ghost")));
        assertEquals(EventOutcome.rejected("a player cannot target themselves"), vote(V1, V1));
        game.apply(new KillPlayerEvent(V2));
        assertEquals(EventOutcome.rejected("player v2 is already dead"), vote(V1, V2));
        assertEquals(Optional.empty(), game.voteOf(V1));
    }

    @Test
    void aDeadPlayerCannotVote() {
        game.apply(new KillPlayerEvent(V1));

        assertEquals(EventOutcome.rejected("player v1 is dead"), vote(V1, W1));
    }

    @Test
    void anUnknownPlayerCannotVote() {
        assertEquals(EventOutcome.rejected("unknown player: ghost"), vote(PlayerId.of("ghost"), W1));
    }

    private static Map<PlayerId, Integer> orderedVotes(PlayerId first, int firstCount, PlayerId second, int secondCount) {
        Map<PlayerId, Integer> votes = new LinkedHashMap<>();
        votes.put(first, firstCount);
        votes.put(second, secondCount);
        return votes;
    }
}
