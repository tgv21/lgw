package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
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
 * The bear tamer: when a day starts, the number of werewolves on their place is announced to everyone.
 */
class GameBearTamerTest {

    private static final PlayerId TAMER = PlayerId.of("tamer");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");
    private static final PlayerId WHITE = PlayerId.of("white");

    private final MutableClock clock = new MutableClock();
    private Game game;

    /** Everyone on {@code a}. */
    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(TAMER, StandardRoles.BEAR_TAMER);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(W2, StandardRoles.WEREWOLF);
        roles.put(WHITE, StandardRoles.WHITE_WEREWOLF);
        game = TestGames.game(GameId.of("g1"), roles, clock);
    }

    private List<GameUpdate> growls(List<GameUpdate> updates) {
        return updates.stream().filter(GameUpdate.BearGrowled.class::isInstance).toList();
    }

    @Test
    void startsInTheVillageWithASpeedOfTwo() {
        assertEquals(Team.VILLAGER, game.teams().get(TAMER));
        assertEquals(2, game.speeds().get(TAMER));
    }

    @Test
    void theBearGrowlsWhenADayStartsWithTheNumberOfWerewolvesAround() {
        game.advancePhase();

        List<GameUpdate> updates = game.advancePhase();

        assertEquals(new GameUpdate.PhaseChanged(Phase.DAY, 2), updates.getFirst());
        assertEquals(new GameUpdate.BearGrowled(TAMER, "a", 3), updates.getLast(),
                "after the phase change; the white werewolf counts");
    }

    @Test
    void notAtNightfall() {
        assertEquals(List.of(), growls(game.advancePhase()));
    }

    @Test
    void onlyCountsThePlayersOnHisPlace() {
        game.advancePhase();
        game.apply(new MovePlayerEvent(W1, "b"));

        assertEquals(List.of(new GameUpdate.BearGrowled(TAMER, "a", 2)), growls(game.advancePhase()));
    }

    @Test
    void growlsWhereHeStands() {
        game.apply(new MovePlayerEvent(TAMER, "b"));
        game.advancePhase();

        assertEquals(List.of(new GameUpdate.BearGrowled(TAMER, "b", 0)), growls(game.advancePhase()));
    }

    @Test
    void countsAWerewolfInACouple() {
        Couple couple = new Couple(1, V1, W1);
        game.player(V1).orElseThrow().enterCouple(couple);
        game.player(W1).orElseThrow().enterCouple(couple);
        game.advancePhase();

        assertEquals(List.of(new GameUpdate.BearGrowled(TAMER, "a", 3)), growls(game.advancePhase()),
                "w1, w2 and the white werewolf, not the villager in love");
    }

    @Test
    void countsAPlayerInfectedDuringTheNight() {
        assertEquals(List.of(new GameUpdate.BearGrowled(TAMER, "a", 2)), growlsAfterInfecting(V1),
                "the infect father and v1, infected this very night");
    }

    @Test
    void countsTheTamerOnceInfected() {
        assertEquals(List.of(new GameUpdate.BearGrowled(TAMER, "a", 2)), growlsAfterInfecting(TAMER),
                "the infect father and the tamer");
    }

    /** The growls of the dawn after an infect father, alone with three villagers, infected {@code victim}. */
    private List<GameUpdate> growlsAfterInfecting(PlayerId victim) {
        PlayerId father = PlayerId.of("father");
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(TAMER, StandardRoles.BEAR_TAMER);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(PlayerId.of("v2"), StandardRoles.VILLAGER);
        roles.put(father, StandardRoles.INFECT_FATHER);
        game = TestGames.game(GameId.of("g2"), roles, clock);
        game.advancePhase();
        assertTrue(game.apply(new UseAbilityEvent(father, Ability.MARK, victim)).accepted());
        assertTrue(game.apply(new UseAbilityEvent(father, Ability.INFECT, null)).accepted());

        return growls(game.advancePhase());
    }

    @Test
    void growlsZeroWithoutWerewolfAround() {
        game.apply(new KillPlayerEvent(W1));
        game.apply(new KillPlayerEvent(W2));
        game.apply(new MovePlayerEvent(WHITE, "b"));
        game.advancePhase();

        assertFalse(game.isOver(), "the white werewolf plays alone");
        assertEquals(List.of(new GameUpdate.BearGrowled(TAMER, "a", 0)), growls(game.advancePhase()));
    }

    @Test
    void theBearOfADeadTamerIsSilent() {
        game.apply(new KillPlayerEvent(TAMER));
        game.advancePhase();

        assertEquals(List.of(), growls(game.advancePhase()));
    }

    @Test
    void growlsEveryDay() {
        game.advancePhase();
        game.advancePhase();
        game.advancePhase();

        assertTrue(growls(game.advancePhase()).contains(new GameUpdate.BearGrowled(TAMER, "a", 3)));
    }
}
