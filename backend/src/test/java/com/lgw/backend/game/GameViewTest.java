package com.lgw.backend.game;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class GameViewTest {

    private static GameView game(GameStatus status) {
        return new GameView("g1", status, "village",
                List.of(new GameView.PlayerView("alice", "Alice", null, "VILLAGER", true, "well"),
                        new GameView.PlayerView("bob", "Bob", null, "VILLAGER", true, "barn"),
                        new GameView.PlayerView("carol", "Carol", null, "WEREWOLF", true, "mill"),
                        new GameView.PlayerView("dave", "Dave", null, "WEREWOLF", false, null)),
                null, null, null, "alice", Instant.parse("2026-12-20T12:00:00Z"));
    }

    private static List<String> teamsSeenBy(String viewer, GameStatus status) {
        return game(status).visibleTo(viewer).players().stream().map(GameView.PlayerView::team).toList();
    }

    @Test
    void aVillagerOnlySeesTheirOwnTeam() {
        assertThat(teamsSeenBy("alice", GameStatus.RUNNING)).containsExactly("VILLAGER", null, null, null);
    }

    @Test
    void aWerewolfSeesTheOtherWerewolves() {
        assertThat(teamsSeenBy("carol", GameStatus.RUNNING)).containsExactly(null, null, "WEREWOLF", "WEREWOLF");
    }

    @Test
    void someoneOutsideTheGameSeesNoTeam() {
        assertThat(teamsSeenBy("mallory", GameStatus.RUNNING)).containsOnlyNulls();
    }

    @Test
    void everyTeamIsShownOnceTheGameIsOverOrWithoutViewer() {
        assertThat(teamsSeenBy("alice", GameStatus.ENDED)).doesNotContainNull();
        assertThat(teamsSeenBy("alice", GameStatus.INTERRUPTED)).doesNotContainNull();
        assertThat(teamsSeenBy(null, GameStatus.RUNNING)).doesNotContainNull();
    }

    @Test
    void onlyTheTeamsAreHidden() {
        GameView.PlayerView bob = game(GameStatus.RUNNING).visibleTo("alice").players().get(1);

        assertThat(bob).isEqualTo(new GameView.PlayerView("bob", "Bob", null, null, true, "barn"));
    }
}
