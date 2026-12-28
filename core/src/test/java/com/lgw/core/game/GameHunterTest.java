package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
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
 * The hunter: learns how many werewolves marked them each night, and shoots a player once dead.
 */
class GameHunterTest {

    private static final GameId GAME_ID = GameId.of("g1");
    private static final PlayerId HUNTER = PlayerId.of("hunter");
    private static final PlayerId WITCH = PlayerId.of("witch");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");

    private final MutableClock clock = new MutableClock();
    private Game game;

    /** Everyone on {@code a}. */
    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(HUNTER, StandardRoles.HUNTER);
        roles.put(WITCH, StandardRoles.WITCH);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(W2, StandardRoles.WEREWOLF);
        game = TestGames.game(GAME_ID, roles, clock);
    }

    private EventOutcome shoot(PlayerId target) {
        return game.apply(new UseAbilityEvent(HUNTER, Ability.SHOOT, target));
    }

    private void mark(PlayerId werewolf, PlayerId target) {
        assertTrue(game.apply(new UseAbilityEvent(werewolf, Ability.MARK, target)).accepted());
    }

    @Test
    void startsInTheVillageWithASpeedOfTwo() {
        assertEquals(Team.VILLAGER, game.teams().get(HUNTER));
        assertEquals(2, game.speeds().get(HUNTER));
    }

    @Test
    void learnsHowManyWerewolvesMarkedHimWhenTheNightEnds() {
        game.advancePhase();
        mark(W1, HUNTER);
        mark(W1, V1);
        mark(W2, V1);

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(List.of(new GameUpdate.MarksCounted(HUNTER, 1), new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES)),
                updates.subList(0, 2), "told before the deaths of the night");
    }

    @Test
    void isToldWhenNobodyMarkedHim() {
        game.advancePhase();

        assertEquals(new GameUpdate.MarksCounted(HUNTER, 0), game.advancePhase().getFirst());
    }

    @Test
    void isToldEvenWhenHeDiesOfTheMarks() {
        game.advancePhase();
        mark(W1, HUNTER);
        mark(W2, HUNTER);

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(List.of(new GameUpdate.MarksCounted(HUNTER, 2), new GameUpdate.PlayerKilled(HUNTER, null, DeathCause.WEREWOLVES),
                new GameUpdate.CorpseAppeared(HUNTER, "a"), new GameUpdate.DeathAbilityAvailable(HUNTER, Ability.SHOOT)),
                updates.subList(0, 4));
    }

    @Test
    void isNotToldOnceDead() {
        game.advancePhase();
        game.apply(new KillPlayerEvent(HUNTER));

        assertFalse(game.advancePhase().stream().anyMatch(GameUpdate.MarksCounted.class::isInstance));
    }

    @Test
    void isToldAtHisDeathThatHeMayShoot() {
        assertEquals(List.of(new GameUpdate.PlayerKilled(HUNTER, null, DeathCause.ADMIN), new GameUpdate.CorpseAppeared(HUNTER, "a"),
                new GameUpdate.DeathAbilityAvailable(HUNTER, Ability.SHOOT)), game.apply(new KillPlayerEvent(HUNTER)).updates());
    }

    @Test
    void isToldTooWhenTheVillageVotesHimOut() {
        game.advancePhase();
        game.advancePhase();
        game.apply(new UseAbilityEvent(W1, Ability.VOTE, HUNTER));

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(List.of(new GameUpdate.PlayerKilled(HUNTER, null, DeathCause.VOTE),
                new GameUpdate.DeathAbilityAvailable(HUNTER, Ability.SHOOT)), updates.subList(1, 3));
        assertTrue(shoot(W1).accepted());
    }

    @Test
    void shootsAPlayerAtOnceOnceDead() {
        game.apply(new KillPlayerEvent(HUNTER));

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerKilled(W1, HUNTER, DeathCause.HUNTER),
                new GameUpdate.CorpseAppeared(W1, "a")), shoot(W1));
        assertFalse(game.player(W1).orElseThrow().isAlive());
    }

    @Test
    void shootsWhereverTheTargetStands() {
        game.apply(new MovePlayerEvent(W1, "b"));
        game.apply(new KillPlayerEvent(HUNTER));

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerKilled(W1, HUNTER, DeathCause.HUNTER),
                new GameUpdate.CorpseAppeared(W1, "b")), shoot(W1));
    }

    @Test
    void notWhileAlive() {
        assertEquals(EventOutcome.rejected("SHOOT can only be used after your death"), shoot(W1));
        game.apply(new KillPlayerEvent(HUNTER));
        assertTrue(shoot(W1).accepted(), "a refused shot costs nothing");
    }

    @Test
    void onceAGame() {
        game.apply(new KillPlayerEvent(HUNTER));
        shoot(W1);

        assertEquals(EventOutcome.rejected("SHOOT already used (limit: 1 per game)"), shoot(W2));
    }

    @Test
    void duringThePhaseOfHisDeathAndTheNextOne() {
        game.apply(new KillPlayerEvent(HUNTER));
        game.advancePhase();

        assertTrue(shoot(W1).accepted());
    }

    @Test
    void notLaterThanThePhaseAfterHisDeath() {
        game.apply(new KillPlayerEvent(HUNTER));
        game.advancePhase();
        game.advancePhase();

        assertEquals(EventOutcome.rejected("SHOOT can only be used until the end of the phase after your death"), shoot(W1));
    }

    @Test
    void needsAnotherLivingPlayer() {
        game.apply(new KillPlayerEvent(V1));
        game.apply(new KillPlayerEvent(HUNTER));

        assertEquals(EventOutcome.rejected("SHOOT needs a target"), shoot(null));
        assertEquals(EventOutcome.rejected("unknown player: ghost"), shoot(PlayerId.of("ghost")));
        assertEquals(EventOutcome.rejected("a player cannot target themselves"), shoot(HUNTER));
        assertEquals(EventOutcome.rejected("player v1 is already dead"), shoot(V1));
    }

    @Test
    void otherAbilitiesStillNeedALivingPlayer() {
        game.apply(new KillPlayerEvent(HUNTER));
        game.advancePhase();
        game.advancePhase();

        assertEquals(EventOutcome.rejected("player hunter is dead"),
                game.apply(new UseAbilityEvent(HUNTER, Ability.VOTE, W1)));
    }

    @Test
    void aPlayerWithoutTheAbilityCannotShoot() {
        game.apply(new KillPlayerEvent(V1));

        assertEquals(EventOutcome.rejected("role villager cannot use SHOOT"),
                game.apply(new UseAbilityEvent(V1, Ability.SHOOT, W1)));
    }

    @Test
    void theShotMayEndTheGame() {
        game.apply(new KillPlayerEvent(W2));
        game.apply(new KillPlayerEvent(HUNTER));
        assertFalse(game.isOver());

        shoot(W1);

        assertEquals(new GameResult(GAME_ID, Team.VILLAGER, List.of(HUNTER, WITCH, V1, V2)), game.result().orElseThrow());
    }

    @Test
    void aRevivedHunterWhoAlreadyShotIsNotToldAgain() {
        game.apply(new KillPlayerEvent(HUNTER));
        shoot(W1);
        game.apply(new UseAbilityEvent(WITCH, Ability.RESURRECT, HUNTER));

        assertFalse(game.apply(new KillPlayerEvent(HUNTER)).updates().stream()
                .anyMatch(GameUpdate.DeathAbilityAvailable.class::isInstance));
    }

    @Test
    void aRevivedHunterWhoDidNotShootMayShootAfterHisNextDeath() {
        game.apply(new KillPlayerEvent(HUNTER));
        game.apply(new UseAbilityEvent(WITCH, Ability.RESURRECT, HUNTER));
        assertEquals(EventOutcome.rejected("SHOOT can only be used after your death"), shoot(W1));
        game.advancePhase();
        game.advancePhase();

        assertTrue(game.apply(new KillPlayerEvent(HUNTER)).updates()
                .contains(new GameUpdate.DeathAbilityAvailable(HUNTER, Ability.SHOOT)));
        assertTrue(shoot(W1).accepted(), "the time limit starts again with the new death");
    }

    @Test
    void aHunterWhoDiesOfLoveMayShoot() {
        PlayerId cupid = PlayerId.of("cupid");
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(cupid, StandardRoles.CUPID);
        roles.put(HUNTER, StandardRoles.HUNTER);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(W2, StandardRoles.WEREWOLF);
        game = TestGames.game(GAME_ID, roles, clock);
        game.advancePhase();
        game.apply(new UseAbilityEvent(cupid, Ability.PAIR, HUNTER, V1, null));

        List<GameUpdate> updates = game.apply(new KillPlayerEvent(V1)).updates();

        assertTrue(updates.contains(new GameUpdate.PlayerKilled(HUNTER, null, DeathCause.LOVE)));
        assertTrue(updates.contains(new GameUpdate.DeathAbilityAvailable(HUNTER, Ability.SHOOT)));
        assertTrue(shoot(W1).accepted());
    }
}
