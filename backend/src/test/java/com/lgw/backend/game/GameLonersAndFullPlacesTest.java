package com.lgw.backend.game;

import static org.assertj.core.api.Assertions.assertThat;

import com.lgw.backend.map.GameMap;
import com.lgw.backend.testsupport.FakeCore;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Warwick's flair kept up to date by the backend, and the full places a player learns about. */
class GameLonersAndFullPlacesTest {

    private static final Instant AT = Instant.parse("2026-12-22T22:00:00Z");

    /** On hamlet: well (4) linked to barn (2), orchard (2) and chapel (2); barn linked to orchard. */
    private static Game game(Map<String, String> positions) {
        Map<String, String> roles = Map.of("wick", "warwick", "vic", "villager", "val", "villager", "vera", "villager");
        Map<String, String> teams = Map.of("wick", "WEREWOLF", "vic", "VILLAGER", "val", "VILLAGER", "vera", "VILLAGER");
        Game.Start start = new Game.Start("hamlet", roles, teams, Map.of(), positions, Phase.NIGHT, 1,
                Duration.ofSeconds(60), Set.of());
        return new Game("g1", null, AT, GameMap.from(FakeCore.HAMLET), List.of("wick", "vic", "val", "vera"), start,
                null, true);
    }

    private static List<String> loners(Game game) {
        return game.view().secrets().get("wick").loners().places();
    }

    @Test
    void thePlayerWarwickLeavesAloneIsALonerAtOnce() {
        Game game = game(Map.of("wick", "barn", "vic", "barn", "val", "well", "vera", "well"));
        game.spotLoners("wick", List.of(), AT);

        game.move("wick", "orchard", AT);

        // Vic stays alone in the barn; Warwick alone in the orchard (the page leaves his own place out).
        assertThat(loners(game)).containsExactlyInAnyOrder("barn", "orchard");
    }

    @Test
    void thePlaceWarwickLeavesEmptyIsNoLongerALoner() {
        Game game = game(Map.of("wick", "barn", "vic", "well", "val", "well", "vera", "chapel"));
        game.spotLoners("wick", List.of("barn", "chapel"), AT);

        game.move("wick", "well", AT);
        assertThat(loners(game)).containsExactly("chapel");

        // A death leaves Vera's place empty, or someone alone.
        game.kill("vera", null, "ADMIN", AT);
        assertThat(loners(game)).isEmpty();
    }

    @Test
    void theHeadcountOfTheLittleGirlFollowsTheMovesAndDeathsOfTheNight() {
        Game game = game(Map.of("wick", "barn", "vic", "barn", "val", "well", "vera", "chapel"));
        game.countPlayers("val", Map.of("well", 1, "barn", 2, "orchard", 0, "chapel", 1), AT);

        game.move("vic", "orchard", AT);
        game.kill("vera", null, "ADMIN", AT);

        GameView view = game.view();
        assertThat(view.visibleTo("val").secrets().get("val").headcount().counts())
                .isEqualTo(Map.of("well", 1, "barn", 1, "orchard", 1, "chapel", 0));
        assertThat(view.visibleTo("wick").secrets()).isEmpty();

        // Once dead, or by day, she counts nobody.
        game.kill("val", null, "ADMIN", AT);
        game.countPlayers("val", Map.of("well", 0), AT);
        assertThat(game.view().secrets()).isEmpty();
        game.countPlayers("vic", Map.of("well", 0), AT);
        game.changePhase(Phase.DAY, 2, AT);
        game.countPlayers("vic", Map.of("well", 0), AT);
        assertThat(game.view().secrets()).isEmpty();
    }

    @Test
    void aLivingPlayerOnlyLearnsWhichPlacesNextToTheirsAreFull() {
        Game game = game(Map.of("wick", "barn", "vic", "barn", "val", "chapel", "vera", "chapel"));

        GameView all = game.view();
        assertThat(all.fullPlaces()).containsExactly("barn", "chapel");
        // Vic, in the barn, is told nothing about the places around: none is full.
        GameView fromBarn = all.visibleTo("vic");
        assertThat(fromBarn.fullPlaces()).isEmpty();
        game.move("vic", "orchard", AT);
        assertThat(game.view().visibleTo("vic").fullPlaces()).isEmpty(); // the barn is no longer full
        game.move("wick", "well", AT);
        assertThat(game.view().visibleTo("wick").fullPlaces()).containsExactly("chapel");
        assertThat(game.view().visibleTo("vic").fullPlaces()).isEmpty();
    }
}
