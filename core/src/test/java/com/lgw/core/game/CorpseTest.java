package com.lgw.core.game;

import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.DeathCause;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorpseTest {

    private static final PlayerId P1 = PlayerId.of("p1");

    @Test
    void liesForOneDayFromTheMomentOfTheDeath() {
        Corpse night = new Corpse(P1, "a", new GameTime(1, Phase.NIGHT));

        assertEquals(new GameTime(2, Phase.NIGHT), night.expiresAt());
        assertFalse(night.expiredAt(new GameTime(1, Phase.NIGHT)));
        assertFalse(night.expiredAt(new GameTime(2, Phase.DAY)));
        assertTrue(night.expiredAt(new GameTime(2, Phase.NIGHT)));
        assertTrue(night.expiredAt(new GameTime(3, Phase.DAY)));

        Corpse day = new Corpse(P1, "a", new GameTime(2, Phase.DAY));
        assertFalse(day.expiredAt(new GameTime(2, Phase.NIGHT)));
        assertTrue(day.expiredAt(new GameTime(3, Phase.DAY)));
    }

    @Test
    void requiresItsFields() {
        GameTime time = new GameTime(1, Phase.DAY);
        assertThrows(NullPointerException.class, () -> new Corpse(null, "a", time));
        assertThrows(NullPointerException.class, () -> new Corpse(P1, null, time));
        assertThrows(NullPointerException.class, () -> new Corpse(P1, "a", null));
    }

    @Test
    void onlyTheVoteAndTheAssassinLeaveNoCorpse() {
        assertTrue(DeathCause.ADMIN.leavesCorpse());
        assertTrue(DeathCause.WEREWOLVES.leavesCorpse());
        assertFalse(DeathCause.VOTE.leavesCorpse());
        assertFalse(DeathCause.ASSASSIN.leavesCorpse());
    }
}
