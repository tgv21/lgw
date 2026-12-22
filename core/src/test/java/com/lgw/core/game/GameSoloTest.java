package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.KillPlayerEvent;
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
 * The {@link Team#SOLO} team: each of its players is alone, and must be the last one standing to win.
 */
class GameSoloTest {

    private static final PlayerId S1 = PlayerId.of("s1");
    private static final PlayerId S2 = PlayerId.of("s2");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId W1 = PlayerId.of("w1");

    private static Game game(Map<PlayerId, Role> roles) {
        return TestGames.game(GameId.of("g1"), roles, new MutableClock());
    }

    private static Map<PlayerId, Role> roles(Object... playersAndRoles) {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        for (int i = 0; i < playersAndRoles.length; i += 2) {
            roles.put((PlayerId) playersAndRoles[i], (Role) playersAndRoles[i + 1]);
        }
        return roles;
    }

    @Test
    void twoSoloPlayersAreNotTogether() {
        Game game = game(roles(S1, StandardRoles.ASSASSIN, S2, StandardRoles.ASSASSIN));

        assertFalse(game.isOver(), "two solo players are two sides");
        assertEquals(Map.of(S1, Team.SOLO, S2, Team.SOLO), game.teams());

        game.apply(new KillPlayerEvent(S2));

        assertEquals(new GameResult(GameId.of("g1"), Team.SOLO, List.of(S1)), game.result().orElseThrow(),
                "the solo player wins alone, not with the other solo player");
    }

    @Test
    void aSoloPlayerKeepsTheGameGoingAgainstASingleTeam() {
        Game game = game(roles(S1, StandardRoles.ASSASSIN, V1, StandardRoles.VILLAGER, V2, StandardRoles.VILLAGER,
                W1, StandardRoles.WEREWOLF));

        game.apply(new KillPlayerEvent(W1));

        assertFalse(game.isOver(), "the villagers are not alone yet");
        game.apply(new KillPlayerEvent(S1));
        assertEquals(new GameResult(GameId.of("g1"), Team.VILLAGER, List.of(V1, V2)), game.result().orElseThrow(),
                "the solo player does not win with the village");
    }

    @Test
    void aSoloPlayerWinsAloneWhenEveryoneElseIsDead() {
        Game game = game(roles(V1, StandardRoles.VILLAGER, S1, StandardRoles.ASSASSIN, W1, StandardRoles.WEREWOLF));

        game.apply(new KillPlayerEvent(V1));
        assertFalse(game.isOver());
        game.apply(new KillPlayerEvent(W1));

        assertTrue(game.isOver());
        assertEquals(new GameResult(GameId.of("g1"), Team.SOLO, List.of(S1)), game.result().orElseThrow());
    }

    @Test
    void aGameOfASingleSoloPlayerIsOverAtOnce() {
        Game game = game(roles(S1, StandardRoles.ASSASSIN));

        assertEquals(new GameResult(GameId.of("g1"), Team.SOLO, List.of(S1)), game.result().orElseThrow());
    }

    @Test
    void aPlayerTurnedSoloPlaysAlone() {
        Game game = game(roles(V1, StandardRoles.VILLAGER, V2, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF));
        game.player(V2).orElseThrow().changeTeam(Team.SOLO);
        game.apply(new KillPlayerEvent(W1));

        assertFalse(game.isOver(), "v2 is no longer with v1");
    }
}
