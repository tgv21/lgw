package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoupleTest {

    private static final PlayerId P1 = PlayerId.of("p1");
    private static final PlayerId P2 = PlayerId.of("p2");
    private static final PlayerId CUPID = PlayerId.of("cupid");

    @Test
    void isBuiltOnTwoLovers() {
        Couple couple = new Couple(3, P1, P2);

        assertEquals(3, couple.number());
        assertEquals(List.of(P1, P2), couple.lovers());
        assertTrue(couple.isLover(P1));
        assertTrue(couple.isLover(P2));
        assertFalse(couple.isLover(CUPID));
        assertEquals(P2, couple.partnerOf(P1));
        assertEquals(P1, couple.partnerOf(P2));
        assertThrows(IllegalArgumentException.class, () -> couple.partnerOf(CUPID));
        assertEquals(List.of(P1, P2), couple.members());
        assertFalse(couple.isBroken());
    }

    @Test
    void mayHoldOtherMembersAfterTheLovers() {
        Couple couple = new Couple(1, P1, P2);

        couple.join(CUPID);

        assertEquals(List.of(CUPID), couple.others());
        assertEquals(List.of(P1, P2, CUPID), couple.members());
        assertFalse(couple.isLover(CUPID));
        assertThrows(IllegalArgumentException.class, () -> couple.join(CUPID));
        assertThrows(IllegalArgumentException.class, () -> couple.join(P1));
        assertThrows(NullPointerException.class, () -> couple.join(null));
    }

    @Test
    void breaksUpOnceAndReleasesTheOtherMembers() {
        Couple couple = new Couple(1, P1, P2);
        couple.join(CUPID);

        assertEquals(List.of(CUPID), couple.breakUp());

        assertTrue(couple.isBroken());
        assertEquals(List.of(), couple.others());
        assertEquals(List.of(P1, P2), couple.lovers(), "the lovers stay known");
        assertThrows(IllegalStateException.class, couple::breakUp);
        assertThrows(IllegalStateException.class, () -> couple.join(PlayerId.of("p3")));
    }

    @Test
    void needsTwoDifferentLoversAndAPositiveNumber() {
        assertThrows(IllegalArgumentException.class, () -> new Couple(1, P1, P1));
        assertThrows(IllegalArgumentException.class, () -> new Couple(0, P1, P2));
        assertThrows(NullPointerException.class, () -> new Couple(1, null, P2));
        assertThrows(NullPointerException.class, () -> new Couple(1, P1, null));
    }

    @Test
    void showsItsState() {
        Couple couple = new Couple(2, P1, P2);
        couple.join(CUPID);

        assertEquals("Couple[2, lovers [p1, p2], others [cupid]]", couple.toString());
        couple.breakUp();
        assertEquals("Couple[2, lovers [p1, p2], others [], broken]", couple.toString());
    }
}
