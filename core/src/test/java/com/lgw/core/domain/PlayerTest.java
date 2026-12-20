package com.lgw.core.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerTest {

    @Test
    void startsAliveWithItsTeam() {
        Player player = new Player(PlayerId.of("p1"), Team.WEREWOLF);

        assertEquals(PlayerId.of("p1"), player.id());
        assertEquals(Team.WEREWOLF, player.team());
        assertTrue(player.isAlive());
    }

    @Test
    void diesWhenKilled() {
        Player player = new Player(PlayerId.of("p1"), Team.VILLAGER);

        player.kill();

        assertFalse(player.isAlive());
    }

    @Test
    void cannotBeKilledTwice() {
        Player player = new Player(PlayerId.of("p1"), Team.VILLAGER);
        player.kill();

        assertThrows(IllegalStateException.class, player::kill);
    }

    @Test
    void requiresIdAndTeam() {
        assertThrows(NullPointerException.class, () -> new Player(null, Team.VILLAGER));
        assertThrows(NullPointerException.class, () -> new Player(PlayerId.of("p1"), null));
    }
}
