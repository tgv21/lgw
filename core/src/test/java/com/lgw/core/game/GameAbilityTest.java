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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Ability#NIGHT_KILL}, on the test line map {@code a (10) — b (1) — c (10)}.
 */
class GameAbilityTest {

    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");

    private Game game;

    /** V1, V2, W1, W2 on {@code a}; V3 on {@code c}. */
    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(W2, StandardRoles.WEREWOLF);
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        roles.keySet().forEach(player -> positions.put(player, "a"));
        positions.put(V3, "c");
        game = TestGames.game(GameId.of("g1"), roles, positions, new MutableClock());
    }

    private EventOutcome nightKill(PlayerId user, PlayerId target) {
        return game.apply(new UseAbilityEvent(user, Ability.NIGHT_KILL, target));
    }

    private void night() {
        if (game.phase() != Phase.NIGHT) {
            game.advancePhase();
        }
    }

    @Test
    void aWerewolfKillsAPlayerOnTheSamePlaceAtNight() {
        night();

        EventOutcome outcome = nightKill(W1, V1);

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerKilled(V1, W1, DeathCause.NIGHT_KILL)), outcome);
        assertFalse(game.player(V1).orElseThrow().isAlive());
        assertEquals(Optional.empty(), game.positionOf(V1));
    }

    @Test
    void notDuringTheDay() {
        assertEquals(EventOutcome.rejected("NIGHT_KILL can only be used during the night"), nightKill(W1, V1));
        assertTrue(game.player(V1).orElseThrow().isAlive());
    }

    @Test
    void againTheNextNight() {
        night();
        nightKill(W1, V1);
        game.advancePhase();
        assertEquals(EventOutcome.rejected("NIGHT_KILL can only be used during the night"), nightKill(W1, V2));

        game.advancePhase();

        assertTrue(nightKill(W1, V2).accepted());
    }

    @Test
    void aWerewolfKillsOncePerNight() {
        night();
        assertTrue(nightKill(W1, V1).accepted());

        assertEquals(EventOutcome.rejected("NIGHT_KILL already used (limit: 1 per phase)"), nightKill(W1, V2));
        assertTrue(game.player(V2).orElseThrow().isAlive());
        assertEquals(List.of(new GameTime(1, Phase.NIGHT)), game.player(W1).orElseThrow().usesOf(Ability.NIGHT_KILL));
    }

    @Test
    void aRejectedUseDoesNotCountAgainstTheLimit() {
        night();
        assertFalse(nightKill(W1, V3).accepted());

        assertTrue(nightKill(W1, V1).accepted());
    }

    @Test
    void aUseDuringTheDayIsRejectedWithoutCountingAgainstTheNight() {
        assertFalse(nightKill(W1, V1).accepted());
        assertEquals(List.of(), game.player(W1).orElseThrow().usesOf(Ability.NIGHT_KILL));

        night();

        assertTrue(nightKill(W1, V1).accepted());
    }

    @Test
    void theLimitFollowsTheRole() {
        Role butcher = new Role("butcher", Team.WEREWOLF, List.of(AbilityGrant.unlimited(Ability.NIGHT_KILL)));
        Role assassin = new Role("assassin", Team.WEREWOLF,
                List.of(new AbilityGrant(Ability.NIGHT_KILL, UsageLimit.perGame(1))));
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        roles.put(W1, butcher);
        roles.put(W2, assassin);
        game = TestGames.game(GameId.of("g2"), roles, new MutableClock());
        night();

        assertTrue(nightKill(W1, V1).accepted());
        assertTrue(nightKill(W1, V2).accepted(), "no limit for the butcher");
        assertTrue(nightKill(W2, W1).accepted(), "first use of the assassin");
        game.advancePhase();
        game.advancePhase();

        assertEquals(EventOutcome.rejected("NIGHT_KILL already used (limit: 1 per game)"), nightKill(W2, V3));
        assertTrue(game.player(V3).orElseThrow().isAlive());
    }

    @Test
    void severalWerewolvesKillInTheSameNight() {
        night();

        assertTrue(nightKill(W1, V1).accepted());
        assertTrue(nightKill(W2, V2).accepted());
    }

    @Test
    void notOnAnotherPlace() {
        night();

        assertEquals(EventOutcome.rejected("player v3 is not on the same place"), nightKill(W1, V3));
    }

    @Test
    void aVillagerHasNoSuchAbility() {
        night();

        assertEquals(EventOutcome.rejected("role villager cannot use NIGHT_KILL"), nightKill(V1, W1));
    }

    @Test
    void aWerewolfMayKillAnotherWerewolf() {
        night();

        assertTrue(nightKill(W1, W2).accepted());
    }

    @Test
    void notOneself() {
        night();

        assertEquals(EventOutcome.rejected("a player cannot target themselves"), nightKill(W1, W1));
    }

    @Test
    void needsATarget() {
        night();

        assertEquals(EventOutcome.rejected("NIGHT_KILL needs a target"), nightKill(W1, null));
    }

    @Test
    void rejectsUnknownPlayers() {
        night();

        assertEquals(EventOutcome.rejected("unknown player: ghost"), nightKill(PlayerId.of("ghost"), V1));
        assertEquals(EventOutcome.rejected("unknown player: ghost"), nightKill(W1, PlayerId.of("ghost")));
    }

    @Test
    void aDeadWerewolfCannotKill() {
        night();
        nightKill(W2, W1);

        assertEquals(EventOutcome.rejected("player w1 is dead"), nightKill(W1, V1));
    }

    @Test
    void aDeadPlayerCannotBeKilledAgain() {
        night();
        nightKill(W1, V1);

        assertEquals(EventOutcome.rejected("player v1 is already dead"), nightKill(W2, V1));
    }

    @Test
    void theLastKillEndsTheGame() {
        game.apply(new KillPlayerEvent(V3));
        night();
        nightKill(W1, V1);
        assertFalse(game.isOver());

        nightKill(W2, V2);

        assertTrue(game.isOver());
        assertEquals(Team.WEREWOLF, game.result().orElseThrow().winningTeam());
    }

    @Test
    void aChangeOfTeamEndsTheGameAtTheNextEvent() {
        night();
        nightKill(W1, V1);
        nightKill(W2, V2);
        game.player(V3).orElseThrow().changeTeam(Team.WEREWOLF);

        assertEquals(EventOutcome.rejected("game is over"), game.apply(new MovePlayerEvent(W1, "b")));

        assertTrue(game.isOver());
        assertEquals(List.of(V3, W1, W2), game.result().orElseThrow().winners());
        assertEquals(Optional.of("a"), game.positionOf(W1));
    }

    @Test
    void aChangeOfTeamEndsTheGameAtTheNextPhaseChange() {
        night();
        nightKill(W1, V1);
        nightKill(W2, V2);
        game.player(V3).orElseThrow().changeTeam(Team.WEREWOLF);

        assertEquals(List.of(), game.advancePhase());

        assertTrue(game.isOver());
        assertEquals(Phase.NIGHT, game.phase());
        assertEquals(Team.WEREWOLF, game.result().orElseThrow().winningTeam());
    }

    @Test
    void theWinnerNoLongerChangesOnceOver() {
        night();
        nightKill(W1, V1);
        nightKill(W2, V2);
        game.player(V3).orElseThrow().changeTeam(Team.WEREWOLF);
        game.advancePhase();

        game.player(V3).orElseThrow().changeTeam(Team.VILLAGER);
        game.apply(new MovePlayerEvent(W1, "b"));

        assertEquals(Team.WEREWOLF, game.result().orElseThrow().winningTeam());
    }

    @Test
    void theAbilityFollowsTheRoleNotTheTeam() {
        game.player(V1).orElseThrow().changeTeam(Team.WEREWOLF);
        night();

        assertEquals(EventOutcome.rejected("role villager cannot use NIGHT_KILL"), nightKill(V1, V2));
    }
}
