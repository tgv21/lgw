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
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
import com.lgw.core.role.AbilityGrant;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.role.UsageLimit;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Ability#MARK} and the kill of the werewolves at the end of each night, on the test line map
 * {@code a (10) — b (1) — c (10)}.
 */
class GameMarkTest {

    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");

    private MutableClock clock;
    private Game game;

    /** V1, V2, W1, W2 on {@code a}; V3 on {@code c}. */
    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        game = newGame(StandardRoles.WEREWOLF, StandardRoles.WEREWOLF, RandomGenerator.of("L64X128MixRandom"));
    }

    private Game newGame(Role w1, Role w2, RandomGenerator random) {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        roles.put(W1, w1);
        roles.put(W2, w2);
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        roles.keySet().forEach(player -> positions.put(player, "a"));
        positions.put(V3, "c");
        return TestGames.game(GameId.of("g1"), roles, positions, clock, random);
    }

    private EventOutcome mark(PlayerId marker, PlayerId target) {
        return game.apply(new UseAbilityEvent(marker, Ability.MARK, target));
    }

    private void night() {
        if (game.phase() != Phase.NIGHT) {
            game.advancePhase();
        }
    }

    /**
     * Ends the night: the updates of the end of the night, without the phase change and the corpses
     * (see {@link GameCorpseTest}).
     */
    private List<GameUpdate> endNight() {
        List<GameUpdate> updates = new ArrayList<>(game.advancePhase());
        updates.removeIf(update -> update instanceof GameUpdate.PhaseChanged
                || update instanceof GameUpdate.CorpseAppeared);
        return updates;
    }

    @Test
    void aMarkKillsNobodyRightAway() {
        night();

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerMarked(W1, V1)), mark(W1, V1));
        assertTrue(game.player(V1).orElseThrow().isAlive());
        assertEquals(Map.of(V1, List.of(W1)), game.marks());
    }

    @Test
    void theMarkedPlayerDiesAtTheEndOfTheNight() {
        night();
        mark(W1, V1);

        assertEquals(List.of(new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES),
                new GameUpdate.CorpseAppeared(V1, "a"), new GameUpdate.PhaseChanged(Phase.DAY, 2)),
                game.advancePhase());
        assertFalse(game.player(V1).orElseThrow().isAlive());
        assertEquals(Optional.empty(), game.positionOf(V1));
    }

    @Test
    void aWerewolfMarksAsManyPlayersAsItLikes() {
        night();

        assertTrue(mark(W1, V1).accepted());
        assertTrue(mark(W1, V2).accepted());
        assertTrue(mark(W1, W2).accepted());

        assertEquals(Map.of(V1, List.of(W1), V2, List.of(W1), W2, List.of(W1)), game.marks());
    }

    @Test
    void butMarksEachPlayerOnce() {
        night();
        mark(W1, V1);

        assertEquals(EventOutcome.rejected("player v1 is already marked by w1"), mark(W1, V1));
        assertTrue(mark(W2, V1).accepted(), "another werewolf may mark them too");
        assertEquals(Map.of(V1, List.of(W1, W2)), game.marks());
    }

    @Test
    void theMostMarkedPlayerDies() {
        night();
        mark(W1, V1);
        mark(W1, V2);
        mark(W2, V2);

        assertEquals(List.of(new GameUpdate.PlayerKilled(V2, null, DeathCause.WEREWOLVES)), endNight());
        assertTrue(game.player(V1).orElseThrow().isAlive());
    }

    @Test
    void aTieIsDrawnAtRandom() {
        for (int draw = 0; draw < 2; draw++) {
            game = newGame(StandardRoles.WEREWOLF, StandardRoles.WEREWOLF, fixedDraw(draw));
            night();
            mark(W1, V1);
            mark(W2, V2);

            PlayerId expected = List.of(V1, V2).get(draw);
            assertEquals(List.of(new GameUpdate.PlayerKilled(expected, null, DeathCause.WEREWOLVES)), endNight());
        }
    }

    @Test
    void aTieKillsOnlyOneOfTheTiedPlayers() {
        night();
        mark(W1, V1);
        mark(W1, V2);

        List<GameUpdate> updates = endNight();

        assertEquals(1, updates.size());
        PlayerId victim = ((GameUpdate.PlayerKilled) updates.getFirst()).player();
        assertTrue(List.of(V1, V2).contains(victim));
    }

    @Test
    void nobodyDiesWithoutMarks() {
        night();

        assertEquals(List.of(new GameUpdate.PhaseChanged(Phase.DAY, 2)), game.advancePhase());
    }

    @Test
    void theMarksAreClearedAtTheEndOfTheNight() {
        night();
        mark(W1, V1);
        mark(W1, V2);
        endNight();
        assertEquals(Map.of(), game.marks());
        game.advancePhase();

        assertTrue(mark(W1, game.player(V1).orElseThrow().isAlive() ? V1 : V2).accepted(),
                "a new night starts without marks");
    }

    @Test
    void onlyDuringTheNight() {
        assertEquals(EventOutcome.rejected("MARK can only be used during the night"), mark(W1, V1));
        assertEquals(Map.of(), game.marks());
    }

    @Test
    void onlyPlayersOnTheSamePlace() {
        night();

        assertEquals(EventOutcome.rejected("player v3 is not on the same place"), mark(W1, V3));
    }

    @Test
    void theMarkStaysWhenTheTargetMovesAway() {
        night();
        mark(W1, V1);
        game.apply(new MovePlayerEvent(V1, "b"));
        clock.advance(Duration.ofSeconds(10));
        game.apply(new MovePlayerEvent(V1, "c"));

        assertEquals(Map.of(V1, List.of(W1)), game.marks());
        assertEquals(List.of(new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES)), endNight());
    }

    @Test
    void marksOfAWerewolfWhoDiedDuringTheNightAreDropped() {
        night();
        mark(W1, V1);
        mark(W2, V2);
        mark(W1, V2);
        game.apply(new KillPlayerEvent(W1));

        assertEquals(Map.of(V2, List.of(W2)), game.marks());
        assertEquals(List.of(new GameUpdate.PlayerKilled(V2, null, DeathCause.WEREWOLVES)), endNight());
    }

    @Test
    void marksOnAPlayerWhoDiedDuringTheNightAreDropped() {
        night();
        mark(W1, V1);
        mark(W2, V1);
        mark(W1, V2);
        game.apply(new KillPlayerEvent(V1));

        assertEquals(List.of(new GameUpdate.PlayerKilled(V2, null, DeathCause.WEREWOLVES)), endNight());
    }

    @Test
    void aVillagerHasNoSuchAbility() {
        night();

        assertEquals(EventOutcome.rejected("role villager cannot use MARK"), mark(V1, W1));
    }

    @Test
    void aWerewolfMayMarkAnotherWerewolf() {
        night();

        assertTrue(mark(W1, W2).accepted());
    }

    @Test
    void notOneself() {
        night();

        assertEquals(EventOutcome.rejected("a player cannot target themselves"), mark(W1, W1));
    }

    @Test
    void needsATarget() {
        night();

        assertEquals(EventOutcome.rejected("MARK needs a target"), mark(W1, null));
    }

    @Test
    void rejectsUnknownPlayers() {
        night();

        assertEquals(EventOutcome.rejected("unknown player: ghost"), mark(PlayerId.of("ghost"), V1));
        assertEquals(EventOutcome.rejected("unknown player: ghost"), mark(W1, PlayerId.of("ghost")));
    }

    @Test
    void aDeadWerewolfCannotMark() {
        night();
        game.apply(new KillPlayerEvent(W1));

        assertEquals(EventOutcome.rejected("player w1 is dead"), mark(W1, V1));
    }

    @Test
    void aDeadPlayerCannotBeMarked() {
        night();
        game.apply(new KillPlayerEvent(V1));

        assertEquals(EventOutcome.rejected("player v1 is already dead"), mark(W2, V1));
    }

    @Test
    void theKillOfTheNightMayEndTheGame() {
        game.apply(new KillPlayerEvent(V2));
        game.apply(new KillPlayerEvent(V3));
        night();
        mark(W1, V1);

        assertEquals(List.of(new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES),
                new GameUpdate.CorpseAppeared(V1, "a")), game.advancePhase(), "no new day once the game is over");
        assertTrue(game.isOver());
        assertEquals(Team.WEREWOLF, game.result().orElseThrow().winningTeam());
        assertEquals(Phase.NIGHT, game.phase());
    }

    @Test
    void theLimitOfARoleStillApplies() {
        Role patient = new Role("patient", Team.WEREWOLF, 1,
                List.of(new AbilityGrant(Ability.MARK, UsageLimit.perPhase(1))));
        game = newGame(patient, StandardRoles.WEREWOLF, RandomGenerator.of("L64X128MixRandom"));
        night();
        assertFalse(mark(W1, V3).accepted(), "a rejected use costs nothing");
        assertTrue(mark(W1, V1).accepted());

        assertEquals(EventOutcome.rejected("MARK already used (limit: 1 per phase)"), mark(W1, V2));
        assertEquals(List.of(new GameTime(1, Phase.NIGHT)), game.player(W1).orElseThrow().usesOf(Ability.MARK));
    }

    @Test
    void theAbilityFollowsTheRoleNotTheTeam() {
        game.player(V1).orElseThrow().changeTeam(Team.WEREWOLF);
        night();

        assertEquals(EventOutcome.rejected("role villager cannot use MARK"), mark(V1, V2));
    }

    @Test
    void aChangeOfTeamEndsTheGameAtTheNextEvent() {
        game.apply(new KillPlayerEvent(V1));
        game.apply(new KillPlayerEvent(V2));
        game.player(V3).orElseThrow().changeTeam(Team.WEREWOLF);

        assertEquals(EventOutcome.rejected("game is over"), game.apply(new MovePlayerEvent(W1, "b")));

        assertTrue(game.isOver());
        assertEquals(List.of(V3, W1, W2), game.result().orElseThrow().winners());
        assertEquals(Optional.of("a"), game.positionOf(W1));
    }

    @Test
    void aChangeOfTeamEndsTheGameAtTheNextPhaseChange() {
        game.apply(new KillPlayerEvent(V1));
        game.apply(new KillPlayerEvent(V2));
        game.player(V3).orElseThrow().changeTeam(Team.WEREWOLF);

        assertEquals(List.of(), game.advancePhase());

        assertTrue(game.isOver());
        assertEquals(Phase.DAY, game.phase());
        assertEquals(Team.WEREWOLF, game.result().orElseThrow().winningTeam());
    }

    @Test
    void theWinnerNoLongerChangesOnceOver() {
        game.apply(new KillPlayerEvent(V1));
        game.apply(new KillPlayerEvent(V2));
        game.player(V3).orElseThrow().changeTeam(Team.WEREWOLF);
        game.advancePhase();

        game.player(V3).orElseThrow().changeTeam(Team.VILLAGER);
        game.apply(new MovePlayerEvent(W1, "b"));

        assertEquals(Team.WEREWOLF, game.result().orElseThrow().winningTeam());
    }

    /** Always draws the given index. */
    private static RandomGenerator fixedDraw(int index) {
        return new RandomGenerator() {
            @Override
            public long nextLong() {
                throw new UnsupportedOperationException();
            }

            @Override
            public int nextInt(int bound) {
                return index;
            }
        };
    }
}
