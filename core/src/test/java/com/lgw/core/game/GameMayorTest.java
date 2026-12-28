package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.BreakTieEvent;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.NameSuccessorEvent;
import com.lgw.core.game.event.RemoveCorpseEvent;
import com.lgw.core.game.event.SkipPhaseEvent;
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
 * The mayor: elected on day 1, breaks the ties, names their successor.
 */
class GameMayorTest {

    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId MAYOR = PlayerId.of("mayor");
    private static final PlayerId W1 = PlayerId.of("w1");

    private Game game;

    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        roles.put(MAYOR, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        game = TestGames.game(GameId.of("g1"), roles, new MutableClock());
    }

    private void vote(PlayerId voter, PlayerId target) {
        assertTrue(game.apply(new UseAbilityEvent(voter, Ability.VOTE, target)).accepted());
    }

    private void elect() {
        vote(V1, MAYOR);
        game.advancePhase();
    }

    /** Day 2, with a tie between V1 and W1. */
    private List<GameUpdate> tie() {
        elect();
        game.advancePhase();
        vote(V2, W1);
        vote(W1, V1);
        return game.advancePhase();
    }

    @Test
    void theVoteOfTheFirstDayElectsTheMayorAndKillsNobody() {
        vote(V1, MAYOR);
        vote(V2, MAYOR);
        vote(MAYOR, V1);

        Map<PlayerId, Integer> votes = new LinkedHashMap<>();
        votes.put(V1, 1);
        votes.put(MAYOR, 2);
        assertEquals(List.of(new GameUpdate.MayorElected(votes, MAYOR), new GameUpdate.PhaseChanged(Phase.NIGHT, 1)),
                game.advancePhase());
        assertEquals(Optional.of(MAYOR), game.mayor());
        assertTrue(game.player(MAYOR).orElseThrow().isAlive());
    }

    @Test
    void theMayorIsDrawnAmongTheMostVotedOnATie() {
        vote(V1, V2);
        vote(V2, V1);
        game.advancePhase();

        assertTrue(List.of(V1, V2).contains(game.mayor().orElseThrow()));
    }

    @Test
    void withoutVotesThereIsNoMayorAndATieEliminatesNobody() {
        game.advancePhase();
        game.advancePhase();
        assertEquals(Optional.empty(), game.mayor());
        vote(V1, W1);
        vote(W1, V1);

        assertEquals(List.of(new GameUpdate.VoteResult(2, Map.of(V1, 1, W1, 1), null),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 2)), game.advancePhase());
    }

    @Test
    void theMayorChoosesWhoIsEliminatedOnATie() {
        assertEquals(List.of(new GameUpdate.TieBreakStarted(MAYOR, List.of(V1, W1), Game.TIE_BREAK_DURATION)), tie());
        assertEquals(Phase.DAY, game.phase());
        assertFalse(game.apply(new UseAbilityEvent(V2, Ability.VOTE, W1)).accepted(), "the vote is over");
        assertFalse(game.apply(new BreakTieEvent(V2, V1)).accepted(), "not the mayor");
        assertFalse(game.apply(new BreakTieEvent(MAYOR, V2)).accepted(), "not tied");

        assertEquals(List.of(new GameUpdate.VoteResult(2, Map.of(V1, 1, W1, 1), V1),
                        new GameUpdate.PlayerKilled(V1, null, DeathCause.VOTE), new GameUpdate.PhaseChanged(Phase.NIGHT, 2)),
                game.apply(new BreakTieEvent(MAYOR, V1)).updates());
        assertFalse(game.isTieBreak());
        assertEquals("there is no tie to break", game.apply(new BreakTieEvent(MAYOR, W1)).reason());
    }

    @Test
    void theTieBreakMayEndTheGame() {
        tie();
        game.apply(new BreakTieEvent(MAYOR, W1));

        assertTrue(game.isOver());
        assertEquals(Phase.DAY, game.phase());
    }

    @Test
    void nobodyIsEliminatedIfTheMayorDoesNotChooseInTime() {
        tie();

        assertEquals(List.of(new GameUpdate.VoteResult(2, Map.of(V1, 1, W1, 1), null),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 2)), game.advancePhase());
    }

    @Test
    void theVotesToSkipTheDayDoNotSkipTheTieBreak() {
        elect();
        game.advancePhase();
        vote(V2, W1);
        vote(W1, V1);
        for (PlayerId player : List.of(V1, V2, V3, MAYOR, W1)) {
            game.apply(new SkipPhaseEvent(player, true));
        }

        assertTrue(game.isTieBreak());
        assertEquals(Phase.DAY, game.phase());
    }

    @Test
    void theDayEndsWhenTheMayorDiesDuringTheTieBreak() {
        tie();

        List<GameUpdate> updates = game.apply(new KillPlayerEvent(MAYOR)).updates();

        assertEquals(new GameUpdate.PhaseChanged(Phase.NIGHT, 2), updates.getLast());
        assertTrue(game.player(V1).orElseThrow().isAlive());
    }

    @Test
    void theDeadMayorNamesTheirSuccessorOnceTheirCorpseIsGone() {
        elect();
        game.apply(new KillPlayerEvent(MAYOR));
        assertFalse(game.apply(new NameSuccessorEvent(MAYOR, V1)).accepted(), "the corpse is still there");
        game.advancePhase();

        List<GameUpdate> updates = game.advancePhase();
        assertEquals(List.of(new GameUpdate.CorpseRemoved(MAYOR, "a"), new GameUpdate.SuccessionOpened(MAYOR, Game.SUCCESSION_DURATION)),
                updates.subList(updates.size() - 2, updates.size()));

        assertFalse(game.apply(new NameSuccessorEvent(V1, V2)).accepted(), "not the mayor");
        assertFalse(game.apply(new NameSuccessorEvent(MAYOR, MAYOR)).accepted(), "dead");
        assertEquals(EventOutcome.applied(new GameUpdate.MayorNamed(MAYOR, V1, false)),
                game.apply(new NameSuccessorEvent(MAYOR, V1)));
        assertEquals(Optional.of(V1), game.mayor());
        assertFalse(game.apply(new NameSuccessorEvent(MAYOR, V2)).accepted(), "only once");
    }

    @Test
    void aReportedCorpseOpensTheSuccessionAtOnce() {
        elect();
        game.apply(new KillPlayerEvent(MAYOR));

        assertEquals(EventOutcome.applied(new GameUpdate.CorpseRemoved(MAYOR, "a"),
                new GameUpdate.SuccessionOpened(MAYOR, Game.SUCCESSION_DURATION)), game.apply(new RemoveCorpseEvent(MAYOR)));
        assertEquals("player mayor has no corpse", game.apply(new RemoveCorpseEvent(MAYOR)).reason());
    }

    @Test
    void aMayorWhoLeavesNoCorpseNamesTheirSuccessorAtOnce() {
        elect();
        game.advancePhase();
        vote(V1, MAYOR);

        assertEquals(new GameUpdate.SuccessionOpened(MAYOR, Game.SUCCESSION_DURATION), game.advancePhase().getLast());
    }

    @Test
    void theSuccessorIsDrawnAmongTheLivingWhenTheMayorDoesNotChoose() {
        elect();
        assertEquals(List.of(), game.drawSuccessor(), "the mayor is alive");
        game.apply(new KillPlayerEvent(MAYOR));
        game.apply(new KillPlayerEvent(V1));
        assertEquals(List.of(), game.drawSuccessor(), "the corpse is still there");
        game.apply(new RemoveCorpseEvent(MAYOR));

        List<GameUpdate> updates = game.drawSuccessor();
        PlayerId successor = game.mayor().orElseThrow();
        assertTrue(List.of(V2, V3, W1).contains(successor));
        assertEquals(List.of(new GameUpdate.MayorNamed(MAYOR, successor, true)), updates);
        assertFalse(game.apply(new NameSuccessorEvent(MAYOR, V2)).accepted(), "too late");
        assertEquals(List.of(), game.drawSuccessor(), "only once");
    }

    @Test
    void nobodyBreaksTheTiesUntilTheSuccessorIsNamed() {
        elect();
        game.apply(new KillPlayerEvent(MAYOR));
        game.advancePhase();
        vote(V2, W1);
        vote(W1, V1);

        assertEquals(new GameUpdate.VoteResult(2, Map.of(V1, 1, W1, 1), null), game.advancePhase().getFirst());
    }
}
