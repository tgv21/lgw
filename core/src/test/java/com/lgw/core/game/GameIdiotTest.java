package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The village idiot ({@link Ability#VILLAGE_IDIOT}).
 */
class GameIdiotTest {

    private static final PlayerId IDIOT = PlayerId.of("idiot");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId W1 = PlayerId.of("w1");

    private Game game;

    /** Starts on day 2, the first day with a vote; nobody is marked during the first night. */
    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(IDIOT, StandardRoles.IDIOT);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        game = TestGames.game(GameId.of("g1"), roles, new MutableClock());
        game.advancePhase();
        game.advancePhase();
    }

    private EventOutcome vote(PlayerId voter, PlayerId target) {
        return game.apply(new UseAbilityEvent(voter, Ability.VOTE, target));
    }

    @Test
    void theIdiotVotesLikeAnyVillager() {
        assertEquals(EventOutcome.applied(new GameUpdate.VoteCast(IDIOT)), vote(IDIOT, W1));
        assertEquals(2, game.player(IDIOT).orElseThrow().speed());
    }

    @Test
    void votedOutTheIdiotSurvivesIsRevealedAndLosesTheVote() {
        vote(V1, IDIOT);
        vote(V2, IDIOT);

        assertEquals(List.of(new GameUpdate.VoteResult(2, Map.of(IDIOT, 2), IDIOT), new GameUpdate.IdiotRevealed(IDIOT),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 2)), game.advancePhase());
        Player idiot = game.player(IDIOT).orElseThrow();
        assertTrue(idiot.isAlive());
        assertEquals("a", game.positionOf(IDIOT).orElseThrow(), "the idiot stays on the map");
        assertFalse(idiot.hasAbility(Ability.VOTE));

        game.advancePhase();
        assertEquals(EventOutcome.rejected("player idiot can no longer use VOTE"), vote(IDIOT, W1));
        assertTrue(vote(V1, W1).accepted());
    }

    @Test
    void theIdiotMayStillBeVotedAgainstAndDiesTheSecondTime() {
        vote(V1, IDIOT);
        game.advancePhase();
        game.advancePhase();
        vote(V1, IDIOT);

        assertEquals(List.of(new GameUpdate.VoteResult(3, Map.of(IDIOT, 1), IDIOT),
                new GameUpdate.PlayerKilled(IDIOT, null, DeathCause.VOTE),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 3)), game.advancePhase());
        assertFalse(game.player(IDIOT).orElseThrow().isAlive());
    }

    @Test
    void theIdiotDiesFromTheWerewolves() {
        game.advancePhase();
        game.apply(new UseAbilityEvent(W1, Ability.MARK, IDIOT));

        assertEquals(new GameUpdate.PlayerKilled(IDIOT, null, DeathCause.WEREWOLVES), game.advancePhase().getFirst());
    }

    @Test
    void theRevealDoesNotEndTheGame() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(IDIOT, StandardRoles.IDIOT);
        roles.put(W1, StandardRoles.WEREWOLF);
        Game duel = TestGames.game(GameId.of("g2"), roles, new MutableClock());
        duel.advancePhase();
        duel.advancePhase();
        duel.apply(new UseAbilityEvent(W1, Ability.VOTE, IDIOT));

        duel.advancePhase();

        assertFalse(duel.isOver());
        assertEquals(Phase.NIGHT, duel.phase());
    }
}
