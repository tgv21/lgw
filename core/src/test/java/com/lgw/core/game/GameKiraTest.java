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
 * Kira: a fast solo player who guesses a role each night; a right guess kills at dawn.
 */
class GameKiraTest {

    private static final GameId GAME_ID = GameId.of("g1");
    private static final PlayerId KIRA = PlayerId.of("kira");
    private static final PlayerId SEER = PlayerId.of("seer");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");

    private final MutableClock clock = new MutableClock();
    private Game game;

    /** Everyone on {@code a}. */
    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(KIRA, StandardRoles.KIRA);
        roles.put(SEER, StandardRoles.SEER);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(W2, StandardRoles.WEREWOLF);
        game = TestGames.game(GAME_ID, roles, clock);
    }

    private EventOutcome guess(PlayerId target, String role) {
        return game.apply(new UseAbilityEvent(KIRA, Ability.GUESS, target, null, role));
    }

    @Test
    void startsAloneWithASpeedOfThree() {
        assertEquals(Team.SOLO, game.teams().get(KIRA));
        assertEquals(3, game.speeds().get(KIRA));
    }

    @Test
    void aRightGuessKillsThePlayerWhenTheNightEnds() {
        game.advancePhase();

        assertEquals(EventOutcome.applied(new GameUpdate.RoleGuessed(KIRA, SEER, "seer")), guess(SEER, "seer"));
        assertTrue(game.player(SEER).orElseThrow().isAlive(), "not before dawn");

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(List.of(new GameUpdate.PlayerKilled(SEER, KIRA, DeathCause.KIRA), new GameUpdate.CorpseAppeared(SEER, "a")),
                updates.subList(0, 2));
    }

    @Test
    void aWrongGuessKillsNobody() {
        game.advancePhase();

        assertEquals(EventOutcome.applied(new GameUpdate.RoleGuessed(KIRA, SEER, "villager")), guess(SEER, "villager"));
        guess(SEER, "villager");

        assertFalse(game.advancePhase().stream().anyMatch(GameUpdate.PlayerKilled.class::isInstance));
    }

    @Test
    void theRoleNameMustMatchExactly() {
        game.advancePhase();
        guess(SEER, "Seer");

        assertTrue(game.advancePhase().stream().noneMatch(GameUpdate.PlayerKilled.class::isInstance));
    }

    @Test
    void guessesWhereverTheTargetStands() {
        game.apply(new MovePlayerEvent(SEER, "b"));
        game.advancePhase();
        guess(SEER, "seer");

        assertEquals(new GameUpdate.PlayerKilled(SEER, KIRA, DeathCause.KIRA), game.advancePhase().getFirst());
    }

    @Test
    void onceANight() {
        game.advancePhase();
        guess(SEER, "villager");

        assertEquals(EventOutcome.rejected("GUESS already used (limit: 1 per phase)"), guess(SEER, "seer"));
        game.advancePhase();
        game.advancePhase();
        assertTrue(guess(SEER, "seer").accepted(), "again the next night");
    }

    @Test
    void onlyAtNight() {
        assertEquals(EventOutcome.rejected("GUESS can only be used during the night"), guess(SEER, "seer"));
    }

    @Test
    void needsAnotherLivingPlayerAndARole() {
        game.apply(new KillPlayerEvent(V1));
        game.advancePhase();

        assertEquals(EventOutcome.rejected("GUESS needs a target"), guess(null, "seer"));
        assertEquals(EventOutcome.rejected("a player cannot target themselves"), guess(KIRA, "kira"));
        assertEquals(EventOutcome.rejected("player v1 is already dead"), guess(V1, "villager"));
        assertEquals(EventOutcome.rejected("GUESS needs a role"), guess(SEER, null));
        assertEquals(EventOutcome.rejected("GUESS needs a role"), guess(SEER, " "));
        assertTrue(guess(SEER, "seer").accepted(), "a refused guess costs nothing");
    }

    @Test
    void nobodyDiesIfKiraDiesBeforeDawn() {
        game.advancePhase();
        guess(SEER, "seer");
        game.apply(new KillPlayerEvent(KIRA));

        assertTrue(game.advancePhase().stream().noneMatch(GameUpdate.PlayerKilled.class::isInstance));
        assertTrue(game.player(SEER).orElseThrow().isAlive());
    }

    @Test
    void killsAtDawnAfterTheVictimOfTheWerewolves() {
        game.advancePhase();
        game.apply(new UseAbilityEvent(W1, Ability.MARK, V1));
        guess(SEER, "seer");

        assertEquals(List.of(new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES), new GameUpdate.CorpseAppeared(V1, "a"),
                new GameUpdate.PlayerKilled(SEER, KIRA, DeathCause.KIRA), new GameUpdate.CorpseAppeared(SEER, "a")),
                game.advancePhase().subList(0, 4));
    }

    @Test
    void theVictimOfTheWerewolvesDiesOnlyOnce() {
        game.advancePhase();
        game.apply(new UseAbilityEvent(W1, Ability.MARK, SEER));
        guess(SEER, "seer");

        List<GameUpdate> deaths = game.advancePhase().stream().filter(GameUpdate.PlayerKilled.class::isInstance).toList();

        assertEquals(List.of(new GameUpdate.PlayerKilled(SEER, null, DeathCause.WEREWOLVES)), deaths);
    }

    @Test
    void aGuessedWerewolfDiesToo() {
        game.advancePhase();
        guess(W2, "werewolf");

        assertEquals(new GameUpdate.PlayerKilled(W2, KIRA, DeathCause.KIRA), game.advancePhase().getFirst());
    }

    @Test
    void winsAloneAsTheLastSurvivor() {
        game.apply(new KillPlayerEvent(SEER));
        game.apply(new KillPlayerEvent(V1));
        game.apply(new KillPlayerEvent(W2));
        game.advancePhase();
        guess(W1, "werewolf");

        game.advancePhase();

        assertEquals(new GameResult(GAME_ID, Team.SOLO, List.of(KIRA)), game.result().orElseThrow());
    }
}
