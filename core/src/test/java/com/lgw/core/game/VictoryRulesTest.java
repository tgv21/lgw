package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.role.AbilityPackage;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VictoryRulesTest {

    private static final GameId GAME = GameId.of("g1");

    private static Player player(String id, Role role) {
        return new Player(PlayerId.of(id), role);
    }

    private static Player dead(Player player) {
        player.kill();
        return player;
    }

    private static Optional<GameResult> evaluate(Player... players) {
        return VictoryRules.evaluate(GAME, List.of(players));
    }

    private static Optional<GameResult> won(Team team, String... winners) {
        return Optional.of(new GameResult(GAME, team, List.of(winners).stream().map(PlayerId::of).toList()));
    }

    @Test
    void theGameGoesOnWithSeveralSidesAlive() {
        assertEquals(Optional.empty(), evaluate(player("v", StandardRoles.VILLAGER), player("w", StandardRoles.WEREWOLF)));
        assertEquals(Optional.empty(), evaluate(player("k", StandardRoles.KIRA), player("a", StandardRoles.ASSASSIN)),
                "each solo player is a side");
    }

    @Test
    void aTeamWinsWithItsDead() {
        assertEquals(won(Team.VILLAGER, "v1", "v2"), evaluate(player("v1", StandardRoles.VILLAGER),
                dead(player("w", StandardRoles.WEREWOLF)), dead(player("v2", StandardRoles.SEER))));
    }

    @Test
    void aSoloPlayerWinsAlone() {
        assertEquals(won(Team.SOLO, "k"), evaluate(player("k", StandardRoles.KIRA), dead(player("a", StandardRoles.ASSASSIN))));
    }

    @Test
    void onlyTheTeamMattersNotWhatThePlayersAre() {
        assertEquals(Optional.empty(), evaluate(player("white", StandardRoles.WHITE_WEREWOLF),
                player("w", StandardRoles.WEREWOLF)), "both are werewolves, in two teams");
        Player villager = player("v1", StandardRoles.VILLAGER);
        villager.gain(AbilityPackage.WEREWOLF);
        assertEquals(won(Team.VILLAGER, "v1", "v2"), evaluate(villager, player("v2", StandardRoles.VILLAGER)));
    }

    @Test
    void aCoupleWinsWithItsMembersAndAgainstTheOtherCouples() {
        Player v = player("v", StandardRoles.VILLAGER);
        Player w = player("w", StandardRoles.WEREWOLF);
        Player cupid = dead(player("c", StandardRoles.CUPID));
        Couple couple = new Couple(1, v.id(), w.id());
        couple.join(cupid.id());
        List.of(v, w, cupid).forEach(member -> member.enterCouple(couple));
        assertEquals(won(Team.COUPLE, "v", "w", "c"), evaluate(cupid, v, w));

        Player x = player("x", StandardRoles.VILLAGER);
        Player y = player("y", StandardRoles.VILLAGER);
        Couple other = new Couple(2, x.id(), y.id());
        List.of(x, y).forEach(member -> member.enterCouple(other));
        assertEquals(Optional.empty(), evaluate(cupid, v, w, x, y));
    }

    @Test
    void nobodyAliveIsADraw() {
        assertEquals(Optional.of(new GameResult(GAME, null, List.of())),
                evaluate(dead(player("v", StandardRoles.VILLAGER)), dead(player("w", StandardRoles.WEREWOLF))));
    }
}
