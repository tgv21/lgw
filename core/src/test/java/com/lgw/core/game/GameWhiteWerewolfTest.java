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
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The white werewolf: plays alone but as a werewolf, and devours a player every other night.
 */
class GameWhiteWerewolfTest {

    private static final GameId GAME_ID = GameId.of("g1");
    private static final PlayerId WHITE = PlayerId.of("white");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId GUARD = PlayerId.of("guard");

    private final MutableClock clock = new MutableClock();

    /** Everyone on {@code a}. */
    private Game game(Object... playersAndRoles) {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        for (int i = 0; i < playersAndRoles.length; i += 2) {
            roles.put((PlayerId) playersAndRoles[i], (Role) playersAndRoles[i + 1]);
        }
        return TestGames.game(GAME_ID, roles, clock);
    }

    private Game standardGame() {
        return game(WHITE, StandardRoles.WHITE_WEREWOLF, W1, StandardRoles.WEREWOLF, V1, StandardRoles.VILLAGER,
                V2, StandardRoles.VILLAGER, V3, StandardRoles.VILLAGER, GUARD, StandardRoles.BODYGUARD);
    }

    private static EventOutcome devour(Game game, PlayerId target) {
        return game.apply(new UseAbilityEvent(WHITE, Ability.DEVOUR, target));
    }

    private static void mark(Game game, PlayerId werewolf, PlayerId target) {
        assertTrue(game.apply(new UseAbilityEvent(werewolf, Ability.MARK, target)).accepted());
    }

    @Test
    void startsAloneWithASpeedOfTwoAndIsFasterAtNight() {
        Game game = standardGame();

        assertEquals(Team.SOLO, game.teams().get(WHITE));
        assertEquals(2, game.speeds().get(WHITE));
        game.advancePhase();
        assertEquals(3, game.speeds().get(WHITE));
        game.advancePhase();
        assertEquals(2, game.speeds().get(WHITE));
    }

    @Test
    void marksWithTheWerewolves() {
        Game game = standardGame();
        game.advancePhase();
        mark(game, WHITE, V1);
        mark(game, W1, V1);

        assertEquals(Map.of(V1, List.of(WHITE, W1)), game.marks());
        assertEquals(new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES), game.advancePhase().getFirst());
    }

    @Test
    void devoursAPlayerWhoDiesAtDawnWithTheVictimOfTheWerewolves() {
        Game game = standardGame();
        game.advancePhase();
        mark(game, W1, V1);

        assertEquals(EventOutcome.applied(new GameUpdate.PreyChosen(WHITE, V2)), devour(game, V2));
        assertTrue(game.player(V2).orElseThrow().isAlive(), "not before dawn");

        assertEquals(List.of(new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES), new GameUpdate.CorpseAppeared(V1, "a"),
                new GameUpdate.PlayerKilled(V2, WHITE, DeathCause.WHITE_WEREWOLF), new GameUpdate.CorpseAppeared(V2, "a")),
                game.advancePhase().subList(0, 4));
    }

    @Test
    void onlyAPlayerOnHisPlace() {
        Game game = standardGame();
        game.apply(new MovePlayerEvent(V2, "b"));
        game.advancePhase();

        assertEquals(EventOutcome.rejected("player v2 is not on the same place"), devour(game, V2));
        assertTrue(devour(game, V3).accepted(), "a refused devouring costs nothing");
    }

    @Test
    void everyOtherNight() {
        Game game = standardGame();
        game.advancePhase();
        devour(game, V1);
        game.advancePhase();
        game.advancePhase();

        assertEquals(EventOutcome.rejected("DEVOUR already used (limit: 1 per phase, not two days in a row)"),
                devour(game, V2));
        game.advancePhase();
        game.advancePhase();
        assertTrue(devour(game, V2).accepted());
    }

    @Test
    void onlyAtNightAndNotHimself() {
        Game game = standardGame();

        assertEquals(EventOutcome.rejected("DEVOUR can only be used during the night"), devour(game, V1));
        game.advancePhase();
        assertEquals(EventOutcome.rejected("a player cannot target themselves"), devour(game, WHITE));
    }

    @Test
    void mayDevourAWerewolf() {
        Game game = standardGame();
        game.advancePhase();
        devour(game, W1);

        assertEquals(new GameUpdate.PlayerKilled(W1, WHITE, DeathCause.WHITE_WEREWOLF), game.advancePhase().getFirst());
    }

    @Test
    void theBodyguardDoesNotProtectFromIt() {
        Game game = standardGame();
        game.apply(new UseAbilityEvent(GUARD, Ability.PROTECT, V1));
        game.advancePhase();
        devour(game, V1);

        assertEquals(new GameUpdate.PlayerKilled(V1, WHITE, DeathCause.WHITE_WEREWOLF), game.advancePhase().getFirst());
    }

    @Test
    void nobodyIsDevouredIfHeDiesBeforeDawn() {
        Game game = standardGame();
        game.advancePhase();
        devour(game, V1);
        game.apply(new KillPlayerEvent(WHITE));

        assertTrue(game.advancePhase().stream().noneMatch(GameUpdate.PlayerKilled.class::isInstance));
    }

    @Test
    void stillDevoursWhenTheWerewolvesKillHimAtDawn() {
        Game game = standardGame();
        game.advancePhase();
        mark(game, W1, WHITE);
        devour(game, V1);

        List<GameUpdate> deaths = game.advancePhase().stream().filter(GameUpdate.PlayerKilled.class::isInstance).toList();

        assertEquals(List.of(new GameUpdate.PlayerKilled(WHITE, null, DeathCause.WEREWOLVES),
                new GameUpdate.PlayerKilled(V1, WHITE, DeathCause.WHITE_WEREWOLF)), deaths);
    }

    @Test
    void winsAloneAsTheLastSurvivor() {
        Game game = game(WHITE, StandardRoles.WHITE_WEREWOLF, W1, StandardRoles.WEREWOLF, V1, StandardRoles.VILLAGER);
        game.advancePhase();
        mark(game, W1, V1);
        devour(game, W1);

        game.advancePhase();

        assertEquals(new GameResult(GAME_ID, Team.SOLO, List.of(WHITE)), game.result().orElseThrow());
    }

    @Test
    void theGameIsADrawWhenTheLastPlayersKillEachOther() {
        Game game = game(WHITE, StandardRoles.WHITE_WEREWOLF, W1, StandardRoles.WEREWOLF);
        game.advancePhase();
        mark(game, W1, WHITE);
        devour(game, W1);

        game.advancePhase();

        assertEquals(new GameResult(GAME_ID, null, List.of()), game.result().orElseThrow());
        assertFalse(game.player(WHITE).orElseThrow().isAlive());
        assertFalse(game.player(W1).orElseThrow().isAlive());
    }
}
