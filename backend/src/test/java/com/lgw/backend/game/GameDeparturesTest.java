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

/** Those who were with a player learn where they went, and nobody else. */
class GameDeparturesTest {

    private static final Instant AT = Instant.parse("2026-12-22T22:00:00Z");
    private static final GameView.Departure ANN_TO_WELL =
            new GameView.Departure("ann", "barn", "well", AT.plusSeconds(20));

    private final Game game = game();

    private static Game game() {
        Map<String, String> roles = Map.of("ann", "villager", "bob", "villager", "cat", "villager", "dan", "villager");
        Map<String, String> teams = Map.of("ann", "VILLAGER", "bob", "VILLAGER", "cat", "VILLAGER", "dan", "VILLAGER");
        Map<String, String> positions = Map.of("ann", "barn", "bob", "barn", "cat", "well", "dan", "chapel");
        Game.Start start = new Game.Start("hamlet", roles, teams, Map.of(), positions, Phase.DAY, 1,
                Duration.ofSeconds(60), Set.of());
        return new Game("g1", null, AT, GameMap.from(FakeCore.HAMLET), List.of("ann", "bob", "cat", "dan"), start,
                null, true);
    }

    private List<GameView.Departure> seenBy(String viewer) {
        return game.view().visibleTo(viewer).departures();
    }

    @Test
    void onlyThePlayersOfThePlaceLeftLearnWhereThePlayerWent() {
        game.move("ann", "well", AT);

        assertThat(seenBy("bob")).containsExactly(ANN_TO_WELL);
        assertThat(seenBy("ann")).isEmpty();
        assertThat(seenBy("cat")).isEmpty();
        assertThat(seenBy("dan")).isEmpty();
        assertThat(seenBy("spectator")).isEmpty();
        // The position itself stays hidden.
        assertThat(game.view().visibleTo("bob").players().getFirst().position()).isNull();
    }

    @Test
    void someoneWhoArrivesAfterwardsLearnsNothing() {
        game.move("ann", "well", AT);
        game.move("cat", "barn", AT.plusSeconds(1));

        assertThat(seenBy("cat")).isEmpty();
        assertThat(seenBy("bob")).containsExactly(ANN_TO_WELL);
    }

    @Test
    void theNextMoveReplacesTheDepartureAndOldOnesAreDropped() {
        game.move("ann", "well", AT);
        game.move("ann", "chapel", AT.plusSeconds(20));

        assertThat(seenBy("bob")).isEmpty();
        assertThat(seenBy("cat")).containsExactly(
                new GameView.Departure("ann", "well", "chapel", AT.plusSeconds(40)));

        game.move("bob", "orchard", AT.plusSeconds(40));
        assertThat(seenBy("cat")).isEmpty();
    }

    @Test
    void aSecretDeathIsNotBetrayedAndADeadWitnessSeesNothing() {
        game.move("ann", "well", AT);
        game.kill("ann", null, "WEREWOLVES", AT.plusSeconds(1));
        assertThat(seenBy("bob")).containsExactly(ANN_TO_WELL);

        game.kill("bob", null, "WEREWOLVES", AT.plusSeconds(2));
        assertThat(seenBy("bob")).isEmpty();
    }
}
