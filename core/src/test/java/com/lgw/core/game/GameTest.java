package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import com.lgw.core.testsupport.TestMaps;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameTest {

    private static final GameId GAME_ID = GameId.of("g1");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");

    private Game game;

    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        roles.put(W2, StandardRoles.WEREWOLF);
        game = TestGames.game(GAME_ID, roles, new MutableClock());
    }

    private static KillPlayerEvent kill(PlayerId target) {
        return new KillPlayerEvent(target);
    }

    @Test
    void startsRunningWithEveryPlayerAlive() {
        assertEquals(GAME_ID, game.id());
        assertFalse(game.isOver());
        assertEquals(Optional.empty(), game.result());
        assertTrue(game.player(V1).orElseThrow().isAlive());
        assertTrue(game.player(W2).orElseThrow().isAlive());
    }

    @Test
    void givesEachPlayerTheBaseTeamOfItsRole() {
        assertEquals(StandardRoles.WEREWOLF, game.roles().get(W1));
        assertEquals(Team.WEREWOLF, game.teams().get(W1));
        assertEquals(StandardRoles.VILLAGER, game.player(V1).orElseThrow().role());
        assertEquals(Team.VILLAGER, game.teams().get(V1));
    }

    @Test
    void describesItsStart() {
        GameStart start = game.start();

        assertEquals(GAME_ID, start.gameId());
        assertEquals(TestMaps.LINE, start.mapName());
        assertEquals(game.roles(), start.roles());
        assertEquals(game.teams(), start.teams());
        assertEquals(List.of(V1, W1, V2, V3, W2), List.copyOf(start.roles().keySet()));
        assertEquals(List.of(V1, W1, V2, V3, W2), List.copyOf(start.positions().keySet()));
        assertTrue(start.positions().values().stream().allMatch("a"::equals));
        assertEquals(Phase.DAY, start.phase());
        assertEquals(1, start.day());
        assertEquals(TestGames.PHASE, start.phaseDuration());
        assertEquals(TestMaps.LINE, game.map().name());
    }

    @Test
    void killsAPlayerByAdministrationCommand() {
        EventOutcome outcome = game.apply(kill(V1));

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerKilled(V1, null, DeathCause.ADMIN),
                new GameUpdate.CorpseAppeared(V1, "a")), outcome);
        assertFalse(game.player(V1).orElseThrow().isAlive());
        assertFalse(game.isOver());
    }

    @Test
    void theAdministrationKillIgnoresThePhase() {
        assertEquals(Phase.DAY, game.phase());

        assertTrue(game.apply(kill(V1)).accepted());
    }

    @Test
    void aDeadPlayerLeavesTheMap() {
        assertEquals(Optional.of("a"), game.positionOf(V1));
        assertEquals(5, game.occupancy("a"));

        game.apply(kill(V1));

        assertEquals(Optional.empty(), game.positionOf(V1));
        assertEquals(4, game.occupancy("a"));
    }

    @Test
    void rejectsKillingAnUnknownPlayer() {
        assertEquals(EventOutcome.rejected("unknown player: ghost"), game.apply(kill(PlayerId.of("ghost"))));
        assertFalse(game.isOver());
    }

    @Test
    void rejectsKillingADeadPlayer() {
        game.apply(kill(V1));

        assertEquals(EventOutcome.rejected("player v1 is already dead"), game.apply(kill(V1)));
    }

    @Test
    void villagersWinWhenTheLastWerewolfDies() {
        game.apply(kill(V1));
        game.apply(kill(W1));
        assertFalse(game.isOver());

        game.apply(kill(W2));

        assertTrue(game.isOver());
        GameResult result = game.result().orElseThrow();
        assertEquals(GAME_ID, result.gameId());
        assertEquals(Team.VILLAGER, result.winningTeam());
        // Dead villagers win too.
        assertEquals(List.of(V1, V2, V3), result.winners());
    }

    @Test
    void werewolvesWinWhenTheLastVillagerDies() {
        game.apply(kill(V1));
        game.apply(kill(V2));
        game.apply(kill(W2));
        assertFalse(game.isOver());

        game.apply(kill(V3));

        assertTrue(game.isOver());
        GameResult result = game.result().orElseThrow();
        assertEquals(Team.WEREWOLF, result.winningTeam());
        assertEquals(List.of(W1, W2), result.winners());
    }

    @Test
    void winnersFollowTheCurrentTeamNotTheRole() {
        game.player(V3).orElseThrow().changeTeam(Team.WEREWOLF);
        game.apply(kill(V1));

        game.apply(kill(V2));

        // V3 is still a villager by role, but plays for the werewolves: only werewolves are left.
        assertTrue(game.isOver());
        assertEquals(Team.WEREWOLF, game.result().orElseThrow().winningTeam());
        assertEquals(List.of(W1, V3, W2), game.result().orElseThrow().winners());
        assertEquals(Team.WEREWOLF, game.teams().get(V3));
    }

    @Test
    void rejectsEveryEventOnceOver() {
        game.apply(kill(W1));
        game.apply(kill(W2));

        assertEquals(EventOutcome.rejected("game is over"), game.apply(kill(V1)));
        assertTrue(game.player(V1).orElseThrow().isAlive());
    }

    @Test
    void aSingleTeamGameIsOverFromTheStart() {
        Game single = TestGames.game(GAME_ID, Map.of(V1, StandardRoles.VILLAGER, V2, StandardRoles.VILLAGER),
                new MutableClock());

        assertTrue(single.isOver());
        assertEquals(Team.VILLAGER, single.result().orElseThrow().winningTeam());
    }

    @Test
    void unknownPlayerLookupIsEmpty() {
        assertEquals(Optional.empty(), game.player(PlayerId.of("ghost")));
    }

    @Test
    void validatesItsArguments() {
        GameSetup setup = new GameSetup(GAME_ID, Map.of(V1, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF),
                TestMaps.line(), Map.of(V1, "a", W1, "a"), TestGames.PHASE);
        assertThrows(NullPointerException.class, () -> new Game(null, new MutableClock(), new Random(0)));
        assertThrows(NullPointerException.class, () -> new Game(setup, null, new Random(0)));
        assertThrows(NullPointerException.class, () -> new Game(setup, new MutableClock(), null));
        assertThrows(NullPointerException.class, () -> game.apply(null));
        assertThrows(IllegalArgumentException.class, () -> new Game(new GameSetup(GAME_ID,
                Map.of(V1, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF), TestMaps.line(),
                Map.of(V1, "a", W1, "nowhere"), TestGames.PHASE), new MutableClock(), new Random(0)), "unknown place");
        assertThrows(IllegalArgumentException.class, () -> new Game(new GameSetup(GAME_ID,
                Map.of(V1, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF), TestMaps.line(),
                Map.of(V1, "b", W1, "b"), TestGames.PHASE), new MutableClock(), new Random(0)), "over capacity");
    }

    @Test
    void resultWinnersAreImmutable() {
        game.apply(kill(W1));
        game.apply(kill(W2));

        assertThrows(UnsupportedOperationException.class,
                () -> game.result().orElseThrow().winners().add(PlayerId.of("x")));
    }
}
