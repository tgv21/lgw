package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
import com.lgw.core.role.AbilityPackage;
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
 * The infect father: a werewolf who, once a game, turns the victim of the werewolves into a werewolf.
 */
class GameInfectFatherTest {

    private static final GameId GAME_ID = GameId.of("g1");
    private static final PlayerId FATHER = PlayerId.of("father");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId GUARD = PlayerId.of("guard");

    private final MutableClock clock = new MutableClock();
    private Game game;

    /** Everyone on {@code a}. */
    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(FATHER, StandardRoles.INFECT_FATHER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(GUARD, StandardRoles.BODYGUARD);
        game = TestGames.game(GAME_ID, roles, clock);
    }

    private EventOutcome infect() {
        return game.apply(new UseAbilityEvent(FATHER, Ability.INFECT, null));
    }

    private void mark(PlayerId werewolf, PlayerId target) {
        assertTrue(game.apply(new UseAbilityEvent(werewolf, Ability.MARK, target)).accepted());
    }

    @Test
    void startsWithTheWerewolvesWithASpeedOfTwoAndIsFasterAtNight() {
        assertEquals(Team.WEREWOLF, game.teams().get(FATHER));
        assertEquals(2, game.speeds().get(FATHER));
        game.advancePhase();
        assertEquals(3, game.speeds().get(FATHER));
    }

    @Test
    void marksLikeAWerewolf() {
        game.advancePhase();
        mark(FATHER, V1);

        assertEquals(new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES), game.advancePhase().getFirst());
    }

    @Test
    void theVictimIsInfectedInsteadOfKilled() {
        game.advancePhase();
        assertEquals(EventOutcome.applied(new GameUpdate.InfectionArmed(FATHER)), infect());
        mark(W1, V1);

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(List.of(new GameUpdate.PlayerInfected(V1), new GameUpdate.InfectionAnnounced()), updates.subList(0, 2));
        assertTrue(updates.stream().noneMatch(GameUpdate.PlayerKilled.class::isInstance));
        Player infected = game.player(V1).orElseThrow();
        assertTrue(infected.isAlive());
        assertEquals(Team.WEREWOLF, infected.team());
        assertTrue(infected.is(AbilityPackage.WEREWOLF));
        assertEquals(StandardRoles.VILLAGER, infected.role(), "the role does not change");
    }

    @Test
    void theInfectedPlayerMarksAndIsFasterAtNightFromTheNextNight() {
        game.advancePhase();
        infect();
        mark(W1, V1);
        game.advancePhase();

        assertEquals(2, game.speeds().get(V1), "not slowed down at daybreak");
        game.advancePhase();
        assertEquals(3, game.speeds().get(V1));
        mark(V1, V2);
        game.advancePhase();
        assertEquals(2, game.speeds().get(V1));
        assertFalse(game.player(V2).orElseThrow().isAlive());
    }

    @Test
    void theDeathOfAnInfectedPlayerSaysTheyWereInfected() {
        game.advancePhase();
        infect();
        mark(W1, V1);
        game.advancePhase();

        assertEquals(List.of(new GameUpdate.PlayerKilled(V1, null, DeathCause.ADMIN, true), new GameUpdate.CorpseAppeared(V1, "a")),
                game.apply(new KillPlayerEvent(V1)).updates());
        assertTrue(game.player(V1).orElseThrow().isInfected());
        assertEquals(new GameUpdate.PlayerKilled(V2, null, DeathCause.ADMIN, false),
                game.apply(new KillPlayerEvent(V2)).updates().getFirst(), "nor for a player never infected");
    }

    @Test
    void aRevivedInfectedPlayerIsStillInfected() {
        PlayerId witch = PlayerId.of("witch");
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(FATHER, StandardRoles.INFECT_FATHER);
        roles.put(witch, StandardRoles.WITCH);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        game = TestGames.game(GAME_ID, roles, clock);
        game.advancePhase();
        infect();
        mark(FATHER, V1);
        game.advancePhase();
        game.apply(new KillPlayerEvent(V1));
        game.apply(new UseAbilityEvent(witch, Ability.RESURRECT, V1));

        assertEquals(Team.WEREWOLF, game.teams().get(V1));
        assertEquals(new GameUpdate.PlayerKilled(V1, null, DeathCause.ADMIN, true),
                game.apply(new KillPlayerEvent(V1)).updates().getFirst());
    }

    @Test
    void onceAGame() {
        game.advancePhase();
        infect();
        game.advancePhase();
        game.advancePhase();

        assertEquals(EventOutcome.rejected("INFECT already used (limit: 1 per game)"), infect());
    }

    @Test
    void onlyAtNight() {
        assertEquals(EventOutcome.rejected("INFECT can only be used during the night"), infect());
    }

    @Test
    void anInfectionWithoutVictimIsLost() {
        game.advancePhase();
        infect();

        assertTrue(game.advancePhase().stream().noneMatch(GameUpdate.PlayerInfected.class::isInstance));
        game.advancePhase();
        mark(W1, V1);
        assertEquals(new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES), game.advancePhase().getFirst());
    }

    @Test
    void noInfectionIfTheInfectFatherDiesBeforeDawn() {
        game.advancePhase();
        infect();
        mark(W1, V1);
        game.apply(new KillPlayerEvent(FATHER));

        assertEquals(new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES), game.advancePhase().getFirst());
    }

    @Test
    void aProtectedVictimIsNeitherKilledNorInfected() {
        game.apply(new UseAbilityEvent(GUARD, Ability.PROTECT, V1));
        game.advancePhase();
        infect();
        mark(W1, V1);

        List<GameUpdate> updates = game.advancePhase();

        assertTrue(updates.stream().noneMatch(update -> update instanceof GameUpdate.PlayerInfected
                || update instanceof GameUpdate.InfectionAnnounced || update instanceof GameUpdate.PlayerKilled));
        assertEquals(Team.VILLAGER, game.teams().get(V1));
    }

    @Test
    void theInfectionMayEndTheGame() {
        game.apply(new KillPlayerEvent(V2));
        game.apply(new KillPlayerEvent(GUARD));
        game.advancePhase();
        infect();
        mark(W1, V1);

        game.advancePhase();

        assertEquals(new GameResult(GAME_ID, Team.WEREWOLF, List.of(FATHER, W1, V1)), game.result().orElseThrow());
    }

    @Test
    void anInfectedLoverMarksWithTheWerewolvesButWinsWithTheCoupleOnly() {
        PlayerId cupid = PlayerId.of("cupid");
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(cupid, StandardRoles.CUPID);
        roles.put(FATHER, StandardRoles.INFECT_FATHER);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(GUARD, StandardRoles.BODYGUARD);
        game = TestGames.game(GAME_ID, roles, clock);
        game.advancePhase();
        game.apply(new UseAbilityEvent(cupid, Ability.PAIR, V1, V2, null));
        infect();
        mark(FATHER, V1);

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(List.of(new GameUpdate.PlayerInfected(V1), new GameUpdate.InfectionAnnounced()), updates.subList(0, 2));
        assertEquals(Team.COUPLE, game.teams().get(V1), "the infected lover still plays for the couple");
        assertEquals(Team.WEREWOLF, game.player(V1).orElseThrow().ownTeam(), "the team they are supposed to have");
        assertTrue(game.player(V1).orElseThrow().hasAbility(Ability.MARK));
        game.advancePhase();
        assertEquals(3, game.speeds().get(V1), "faster at night like a werewolf");
        mark(V1, GUARD);
        game.advancePhase();
        assertFalse(game.player(GUARD).orElseThrow().isAlive(), "the infected lover marks with the werewolves");
        assertFalse(game.isOver(), "the infected lover does not win with the werewolves");

        game.apply(new KillPlayerEvent(FATHER));

        assertEquals(new GameResult(GAME_ID, Team.COUPLE, List.of(V1, V2, cupid)), game.result().orElseThrow());
    }

    @Test
    void anInfectedCupidStaysInTheCoupleAndIsAWerewolfOnceItBreaks() {
        PlayerId cupid = PlayerId.of("cupid");
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(cupid, StandardRoles.CUPID);
        roles.put(FATHER, StandardRoles.INFECT_FATHER);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(GUARD, StandardRoles.BODYGUARD);
        game = TestGames.game(GAME_ID, roles, clock);
        game.advancePhase();
        game.apply(new UseAbilityEvent(cupid, Ability.PAIR, V1, V2, null));
        infect();
        mark(FATHER, cupid);

        game.advancePhase();

        assertEquals(Team.COUPLE, game.teams().get(cupid), "the infected cupid stays in the couple");
        assertEquals(Team.WEREWOLF, game.player(cupid).orElseThrow().ownTeam());
        assertTrue(game.player(cupid).orElseThrow().hasAbility(Ability.MARK));
        assertTrue(game.apply(new KillPlayerEvent(V1)).updates()
                .contains(new GameUpdate.CoupleLeft(1, cupid, Team.WEREWOLF)));
        assertEquals(Team.WEREWOLF, game.teams().get(cupid), "the team the infected cupid is supposed to have");
    }

    @Test
    void anInfectedLoverIsAWerewolfOnceTheCoupleBreaksEvenDead() {
        PlayerId cupid = PlayerId.of("cupid");
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(cupid, StandardRoles.CUPID);
        roles.put(FATHER, StandardRoles.INFECT_FATHER);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(GUARD, StandardRoles.BODYGUARD);
        game = TestGames.game(GAME_ID, roles, clock);
        game.advancePhase();
        game.apply(new UseAbilityEvent(cupid, Ability.PAIR, V1, V2, null));
        infect();
        mark(FATHER, V1);
        game.advancePhase();

        List<GameUpdate> updates = game.apply(new KillPlayerEvent(V2)).updates();

        assertEquals(new GameUpdate.PlayerKilled(V1, null, DeathCause.LOVE, true), updates.get(2),
                "the death of the infected lover says so");
        assertTrue(updates.contains(new GameUpdate.CoupleLeft(1, V1, Team.WEREWOLF)));
        assertEquals(Team.WEREWOLF, game.teams().get(V1));
        game.apply(new KillPlayerEvent(GUARD));
        game.apply(new KillPlayerEvent(cupid));
        assertEquals(new GameResult(GAME_ID, Team.WEREWOLF, List.of(FATHER, V1)), game.result().orElseThrow(),
                "the dead infected lover wins with the werewolves");
    }
}
