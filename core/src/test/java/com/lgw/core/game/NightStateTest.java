package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.DeathCause;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NightStateTest {

    private static final PlayerId A = PlayerId.of("a");
    private static final PlayerId B = PlayerId.of("b");
    private static final PlayerId C = PlayerId.of("c");
    private static final PlayerId D = PlayerId.of("d");
    private static final List<PlayerId> PLAYERS = List.of(A, B, C, D);

    private final NightState night = new NightState();
    private final Set<PlayerId> alive = new HashSet<>(PLAYERS);

    private NightState.Outcome close() {
        return night.close(alive::contains, PLAYERS, new Random(0));
    }

    private static NightState.DawnKill kill(PlayerId killer, PlayerId victim) {
        return new NightState.DawnKill(killer, victim, DeathCause.KIRA);
    }

    @Test
    void aQuietNightDecidesNothing() {
        assertEquals(new NightState.Outcome(Map.of(), Optional.empty(), false, List.of()), close());
    }

    @Test
    void theMostMarkedPlayerIsTheVictim() {
        assertTrue(night.mark(A, C));
        assertFalse(night.mark(A, C), "already marked");
        night.mark(B, C);
        night.mark(B, D);

        NightState.Outcome outcome = close();

        assertEquals(Optional.of(C), outcome.victim());
        assertEquals(Map.of(C, List.of(A, B), D, List.of(B)), outcome.marks());
    }

    @Test
    void aProtectedVictimIsSavedButTheMarksAreStillTold() {
        night.mark(A, C);
        night.protect(D, C, 1);

        NightState.Outcome outcome = close();

        assertEquals(Optional.empty(), outcome.victim());
        assertEquals(Map.of(C, List.of(A)), outcome.marks());
    }

    @Test
    void onlyWhatLivingPlayersRecordedCounts() {
        night.mark(A, C);
        night.mark(B, C);
        night.protect(D, C, 1);
        night.armInfection(D);
        night.scheduleDawnKill(kill(D, A));
        alive.remove(D);

        assertEquals(new NightState.Outcome(Map.of(C, List.of(A, B)), Optional.of(C), false, List.of()), close());
    }

    @Test
    void theInfectionAndTheDawnKillsAreToldInSchedulingOrder() {
        night.armInfection(A);
        night.scheduleDawnKill(kill(C, A));
        night.scheduleDawnKill(kill(B, D));

        NightState.Outcome outcome = close();

        assertTrue(outcome.infection());
        assertEquals(List.of(kill(C, A), kill(B, D)), outcome.dawnKills());
    }

    @Test
    void aKillerSchedulesOneDeath() {
        night.scheduleDawnKill(kill(A, B));
        night.scheduleDawnKill(kill(A, C));

        assertEquals(List.of(kill(A, C)), close().dawnKills());
    }

    @Test
    void closingClearsTheNight() {
        night.mark(A, C);
        night.armInfection(A);
        night.scheduleDawnKill(kill(B, D));
        night.protect(D, C, 1);
        close();
        night.mark(A, C);

        assertEquals(new NightState.Outcome(Map.of(C, List.of(A)), Optional.of(C), false, List.of()), close(),
                "the protection is over too");
    }

    @Test
    void forgettingAPlayerDropsWhatTheyRecordedAndWhatWasAgainstThem() {
        night.mark(A, B);
        night.mark(B, A);
        night.armInfection(A);
        night.scheduleDawnKill(kill(A, C));
        night.scheduleDawnKill(kill(D, A));
        night.protect(A, B, 1);
        night.mark(C, B);

        night.forget(A);

        assertEquals(new NightState.Outcome(Map.of(B, List.of(C)), Optional.of(B), false, List.of()), close());
    }

    @Test
    void remembersTheLastProtectionAfterTheNightAndTheDeathOfTheProtector() {
        night.protect(D, C, 1);
        close();
        night.forget(D);

        assertEquals(Optional.of(C), night.protectedOn(D, 1));
        assertEquals(Optional.empty(), night.protectedOn(D, 2));
        assertEquals(Optional.empty(), night.protectedOn(A, 1));
        night.protect(D, A, 2);
        assertEquals(Optional.empty(), night.protectedOn(D, 1), "only the last one is known");
    }

    @Test
    void refusesMissingPlayers() {
        assertThrows(NullPointerException.class, () -> night.protect(null, A, 1));
        assertThrows(NullPointerException.class, () -> night.protect(A, null, 1));
        assertThrows(NullPointerException.class, () -> night.armInfection(null));
        assertThrows(NullPointerException.class, () -> new NightState.DawnKill(null, A, DeathCause.KIRA));
        assertThrows(NullPointerException.class, () -> new NightState.DawnKill(A, null, DeathCause.KIRA));
        assertThrows(NullPointerException.class, () -> new NightState.DawnKill(A, B, null));
    }
}
