package com.lgw.core.game;

import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.role.Ability;
import com.lgw.core.role.StandardRoles;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerTest {

    @Test
    void startsAliveInTheBaseTeamOfItsRole() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.WEREWOLF);

        assertEquals(PlayerId.of("p1"), player.id());
        assertEquals(StandardRoles.WEREWOLF, player.role());
        assertEquals(Team.WEREWOLF, player.team());
        assertTrue(player.isAlive());
    }

    @Test
    void canChangeTeamWithoutChangingRole() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);

        player.changeTeam(Team.WEREWOLF);

        assertEquals(Team.WEREWOLF, player.team());
        assertEquals(StandardRoles.VILLAGER, player.role());
        assertEquals(Team.VILLAGER, player.role().baseTeam());
        assertThrows(NullPointerException.class, () -> player.changeTeam(null));
    }

    @Test
    void diesWhenKilled() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);

        player.kill();

        assertFalse(player.isAlive());
        assertTrue(player.toString().contains("dead"));
    }

    @Test
    void cannotBeKilledTwice() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.VILLAGER);
        player.kill();

        assertThrows(IllegalStateException.class, player::kill);
    }

    @Test
    void requiresIdAndRole() {
        assertThrows(NullPointerException.class, () -> new Player(null, StandardRoles.VILLAGER));
        assertThrows(NullPointerException.class, () -> new Player(PlayerId.of("p1"), null));
    }

    @Test
    void remembersWhenItUsedEachAbility() {
        Player player = new Player(PlayerId.of("p1"), StandardRoles.WEREWOLF);
        GameTime night1 = new GameTime(1, Phase.NIGHT);
        GameTime night2 = new GameTime(2, Phase.NIGHT);
        assertEquals(List.of(), player.usesOf(Ability.NIGHT_KILL));

        player.recordUse(Ability.NIGHT_KILL, night1);
        player.recordUse(Ability.NIGHT_KILL, night2);

        assertEquals(List.of(night1, night2), player.usesOf(Ability.NIGHT_KILL));
        assertThrows(UnsupportedOperationException.class, () -> player.usesOf(Ability.NIGHT_KILL).clear());
        assertThrows(NullPointerException.class, () -> player.recordUse(null, night1));
        assertThrows(NullPointerException.class, () -> player.recordUse(Ability.NIGHT_KILL, null));
        assertThrows(NullPointerException.class, () -> player.usesOf(null));
    }
}
