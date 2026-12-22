package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.GameUpdate;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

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
}
