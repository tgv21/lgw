package com.lgw.core.game;

import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.game.event.SendCoupleMessageEvent;
import com.lgw.core.domain.Team;
import com.lgw.core.role.Ability;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.GameUpdate;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Checks of the updates added with the roles.
 */
class GameUpdateTest {

    private static final PlayerId P1 = PlayerId.of("p1");
    private static final PlayerId P2 = PlayerId.of("p2");

    @Test
    void requireTheirFields() {
        assertThrows(NullPointerException.class, () -> new GameUpdate.RoleSeen(null, P2, "seer"));
        assertThrows(NullPointerException.class, () -> new GameUpdate.RoleSeen(P1, null, "seer"));
        assertThrows(NullPointerException.class, () -> new GameUpdate.RoleSeen(P1, P2, null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.RoleAnnounced(null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.PlayerProtected(null, P2));
        assertThrows(NullPointerException.class, () -> new GameUpdate.PlayerProtected(P1, null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.IdiotRevealed(null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.LonersSpotted(null, List.of()));
        assertThrows(NullPointerException.class, () -> new GameUpdate.LonersSpotted(P1, null));
    }

    @Test
    void theSpottedPlacesAreCopied() {
        List<String> places = new ArrayList<>(List.of("a"));
        GameUpdate.LonersSpotted spotted = new GameUpdate.LonersSpotted(P1, places);
        places.add("b");

        assertEquals(List.of("a"), spotted.places());
        assertThrows(UnsupportedOperationException.class, () -> spotted.places().add("c"));
    }

    @Test
    void corpseAndRevivalUpdatesRequireTheirFields() {
        assertThrows(NullPointerException.class, () -> new GameUpdate.CorpseAppeared(null, "a"));
        assertThrows(NullPointerException.class, () -> new GameUpdate.CorpseAppeared(P1, null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.CorpseRemoved(null, "a"));
        assertThrows(NullPointerException.class, () -> new GameUpdate.CorpseRemoved(P1, null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.PlayerRevived(null, P2, "a"));
        assertThrows(NullPointerException.class, () -> new GameUpdate.PlayerRevived(P1, null, "a"));
        assertThrows(NullPointerException.class, () -> new GameUpdate.PlayerRevived(P1, P2, null));
    }

    @Test
    void theUpdatesOfTheNewRolesRequireTheirFields() {
        assertThrows(NullPointerException.class, () -> new GameUpdate.DeathAbilityAvailable(null, Ability.SHOOT));
        assertThrows(NullPointerException.class, () -> new GameUpdate.DeathAbilityAvailable(P1, null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.MarksCounted(null, 0));
        assertThrows(NullPointerException.class, () -> new GameUpdate.BearGrowled(null, "a", 0));
        assertThrows(NullPointerException.class, () -> new GameUpdate.BearGrowled(P1, null, 0));
        assertThrows(NullPointerException.class, () -> new GameUpdate.CoupleFormed(1, null, P2));
        assertThrows(NullPointerException.class, () -> new GameUpdate.CoupleFormed(1, P1, null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.CoupleJoined(1, null, List.of()));
        assertThrows(NullPointerException.class, () -> new GameUpdate.CoupleJoined(1, P1, null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.CoupleLeft(1, null, Team.VILLAGER));
        assertThrows(NullPointerException.class, () -> new GameUpdate.CoupleLeft(1, P1, null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.CoupleMessage(1, null, P2, "hi"));
        assertThrows(NullPointerException.class, () -> new GameUpdate.CoupleMessage(1, P1, null, "hi"));
        assertThrows(NullPointerException.class, () -> new GameUpdate.CoupleMessage(1, P1, P2, null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.RoleGuessed(null, P2, "seer"));
        assertThrows(NullPointerException.class, () -> new GameUpdate.RoleGuessed(P1, null, "seer"));
        assertThrows(NullPointerException.class, () -> new GameUpdate.RoleGuessed(P1, P2, null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.PreyChosen(null, P2));
        assertThrows(NullPointerException.class, () -> new GameUpdate.PreyChosen(P1, null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.InfectionArmed(null));
        assertThrows(NullPointerException.class, () -> new GameUpdate.PlayerInfected(null));
    }

    @Test
    void aDeathIsOfANonInfectedPlayerUnlessStated() {
        assertEquals(new GameUpdate.PlayerKilled(P1, P2, DeathCause.HUNTER, false),
                new GameUpdate.PlayerKilled(P1, P2, DeathCause.HUNTER));
        assertTrue(new GameUpdate.PlayerKilled(P1, null, DeathCause.ADMIN, true).infected());
    }

    @Test
    void theLoversOfAJoinedCoupleAreCopied() {
        List<PlayerId> lovers = new ArrayList<>(List.of(P1, P2));
        GameUpdate.CoupleJoined joined = new GameUpdate.CoupleJoined(1, PlayerId.of("cupid"), lovers);
        lovers.clear();

        assertEquals(List.of(P1, P2), joined.lovers());
    }

    @Test
    void theEventsOfTheNewRolesRequireTheirFields() {
        assertThrows(NullPointerException.class, () -> new SendCoupleMessageEvent(null, "hi"));
        assertThrows(NullPointerException.class, () -> new SendCoupleMessageEvent(P1, null));
        assertEquals(new UseAbilityEvent(P1, Ability.MARK, P2, null, null), new UseAbilityEvent(P1, Ability.MARK, P2));
    }
}
