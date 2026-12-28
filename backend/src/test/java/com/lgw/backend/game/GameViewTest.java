package com.lgw.backend.game;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class GameViewTest {

    /** A player whose role is the usual one of their team. */
    private static GameView.PlayerView player(String id, String team, boolean alive, String position) {
        return player(id, team, alive, position, null);
    }

    private static GameView.PlayerView player(String id, String team, boolean alive, String position, String killer) {
        String role = "WEREWOLF".equals(team) ? "werewolf" : "villager";
        String name = Character.toUpperCase(id.charAt(0)) + id.substring(1);
        return new GameView.PlayerView(id, name, null, role, team, alive, position, killer);
    }

    private static GameView view(GameStatus status, GameView.PlayerView... players) {
        return new GameView("g1", status, "village", Phase.NIGHT, 1, 60, null, List.of(players), List.of(), true, Map.of(),
                null, null, null, "alice", Instant.parse("2026-12-20T12:00:00Z"));
    }

    private static GameView game(GameStatus status) {
        return view(status,
                player("alice", "VILLAGER", true, "well"),
                player("bob", "VILLAGER", true, "barn"),
                player("carol", "WEREWOLF", true, "mill"),
                player("dave", "WEREWOLF", false, null, "carol"));
    }

    private static <T> List<T> seenBy(String viewer, GameView game, Function<GameView.PlayerView, T> field) {
        return game.visibleTo(viewer).players().stream().map(field).toList();
    }

    private static List<String> teamsSeenBy(String viewer, GameStatus status) {
        return seenBy(viewer, game(status), GameView.PlayerView::team);
    }

    @Test
    void aVillagerOnlySeesTheirOwnRoleAndTeam() {
        assertThat(teamsSeenBy("alice", GameStatus.RUNNING)).containsExactly("VILLAGER", null, null, "WEREWOLF");
        assertThat(seenBy("alice", game(GameStatus.RUNNING), GameView.PlayerView::role))
                .containsExactly("villager", null, null, "werewolf"); // dave is dead: his role is announced
    }

    @Test
    void aWerewolfSeesTheOtherWerewolves() {
        assertThat(teamsSeenBy("carol", GameStatus.RUNNING)).containsExactly(null, null, "WEREWOLF", "WEREWOLF");
        assertThat(seenBy("carol", game(GameStatus.RUNNING), GameView.PlayerView::role))
                .containsExactly(null, null, "werewolf", "werewolf");
    }

    @Test
    void onlyTheWerewolvesSeeTheMarks() {
        GameView game = game(GameStatus.RUNNING);

        assertThat(game.showsMarksTo("carol")).isTrue();
        assertThat(game.showsMarksTo("dave")).as("a dead werewolf").isTrue();
        assertThat(game.showsMarksTo("alice")).isFalse();
        assertThat(game.showsMarksTo("mallory")).as("outside the game").isFalse();
        assertThat(game.showsMarksTo(null)).as("dev tools").isTrue();
    }

    @Test
    void someoneOutsideTheGameOnlySeesTheTeamsOfTheDead() {
        assertThat(teamsSeenBy("mallory", GameStatus.RUNNING)).containsExactly(null, null, null, "WEREWOLF");
    }

    @Test
    void everyTeamIsShownOnceTheGameIsOverOrWithoutViewer() {
        assertThat(teamsSeenBy("alice", GameStatus.ENDED)).doesNotContainNull();
        assertThat(teamsSeenBy("alice", GameStatus.INTERRUPTED)).doesNotContainNull();
        assertThat(teamsSeenBy(null, GameStatus.RUNNING)).doesNotContainNull();
    }

    @Test
    void onlyTheRolesTeamsPositionsAndKillersAreHidden() {
        GameView seen = game(GameStatus.RUNNING).visibleTo("alice");

        assertThat(seen.players().get(1)).isEqualTo(new GameView.PlayerView("bob", "Bob", null, null, null, true, null, null));
        assertThat(seen.phase()).isEqualTo(Phase.NIGHT);
        assertThat(seen.day()).isEqualTo(1);
    }

    @Test
    void onlyTheKillerKnowsWhoTheyKilled() {
        assertThat(seenBy("bob", game(GameStatus.RUNNING), GameView.PlayerView::killedBy)).containsOnlyNulls();
        assertThat(seenBy("dave", game(GameStatus.RUNNING), GameView.PlayerView::killedBy)).containsOnlyNulls();
        assertThat(seenBy("carol", game(GameStatus.RUNNING), GameView.PlayerView::killedBy))
                .containsExactly(null, null, null, "carol");
        assertThat(seenBy("bob", game(GameStatus.ENDED), GameView.PlayerView::killedBy))
                .containsExactly(null, null, null, "carol");
    }

    @Test
    void aPlayerOnlySeesThePlayersOnTheirPlace() {
        GameView game = view(GameStatus.RUNNING,
                player("alice", "VILLAGER", true, "well"),
                player("bob", "VILLAGER", true, "well"),
                player("carol", "WEREWOLF", true, "mill"),
                player("dave", "WEREWOLF", true, "barn"));

        assertThat(seenBy("alice", game, GameView.PlayerView::position)).containsExactly("well", "well", null, null);
        // A werewolf sees the team of the other werewolves, not where they are.
        assertThat(seenBy("carol", game, GameView.PlayerView::position)).containsExactly(null, null, "mill", null);
        assertThat(game.visibleTo("carol").players().get(3).team()).isEqualTo("WEREWOLF");
        // Only the team of the pack: not the exact role of each werewolf.
        assertThat(game.visibleTo("carol").players().get(3).role()).isNull();
        assertThat(game.visibleTo("carol").players().get(2).role()).isEqualTo("werewolf");
    }

    @Test
    void theDeadSeeEveryPositionAndSpectatorsNone() {
        assertThat(seenBy("dave", game(GameStatus.RUNNING), GameView.PlayerView::position))
                .containsExactly("well", "barn", "mill", null);
        // They still do not see the secret teams of the living.
        assertThat(teamsSeenBy("dave", GameStatus.RUNNING).getFirst()).isNull();
        // A spectator may be another account of a player.
        assertThat(seenBy("mallory", game(GameStatus.RUNNING), GameView.PlayerView::position)).containsOnlyNulls();
        assertThat(teamsSeenBy("mallory", GameStatus.RUNNING)).containsExactly(null, null, null, "WEREWOLF");
    }

    @Test
    void aSpectatorLearnsNeitherTheSecretDeathsNorTheCorpsesNorTheSecretLog() {
        Instant at = Instant.parse("2026-12-20T12:00:00Z");
        Map<String, String> roles = Map.of("ann", "villager", "bob", "villager", "cat", "werewolf");
        Game game = new Game("g1", null, at, null, List.of("ann", "bob", "cat"),
                new Game.Start("hamlet", roles, Map.of("ann", "VILLAGER", "bob", "VILLAGER", "cat", "WEREWOLF"),
                        Map.of(), Map.of("ann", "barn", "bob", "well", "cat", "barn"), Phase.NIGHT, 1,
                        java.time.Duration.ofSeconds(60), java.util.Set.of()), null, true);
        game.kill("ann", null, "WEREWOLVES", at);

        GameView seen = game.view().visibleTo("mallory");

        assertThat(seen.players()).allMatch(GameView.PlayerView::alive)
                .allMatch(player -> player.role() == null && player.position() == null && player.deathCause() == null);
        assertThat(seen.corpses()).isEmpty();
        assertThat(seen.fullPlaces()).isEmpty();
        assertThat(seen.log()).noneMatch(entry -> Boolean.TRUE.equals(entry.secret()));
    }

    @Test
    void everyPositionIsShownOnceTheGameIsOverOrWithoutViewer() {
        assertThat(seenBy("alice", game(GameStatus.ENDED), GameView.PlayerView::position))
                .containsExactly("well", "barn", "mill", null);
        assertThat(seenBy(null, game(GameStatus.RUNNING), GameView.PlayerView::position))
                .containsExactly("well", "barn", "mill", null);
    }

    @Test
    void everybodySeesWhoVotedButOnlyTheVoterSeesAgainstWhom() {
        GameView game = view(GameStatus.RUNNING,
                new GameView.PlayerView("alice", "Alice", null, "villager", "VILLAGER", true, "well", null,
                        null, true, "carol"),
                new GameView.PlayerView("bob", "Bob", null, "villager", "VILLAGER", true, "barn", null,
                        null, false, null),
                new GameView.PlayerView("carol", "Carol", null, "werewolf", "WEREWOLF", true, "mill", null,
                        null, true, "alice"),
                new GameView.PlayerView("dave", "Dave", null, "villager", "VILLAGER", false, null, null,
                        "VOTE", false, null));

        assertThat(seenBy("bob", game, GameView.PlayerView::voted)).containsExactly(true, false, true, false);
        assertThat(seenBy("bob", game, GameView.PlayerView::votedFor)).containsOnlyNulls();
        assertThat(seenBy("alice", game, GameView.PlayerView::votedFor)).containsExactly("carol", null, null, null);
        assertThat(seenBy("carol", game, GameView.PlayerView::votedFor)).containsExactly(null, null, "alice", null);
        // The cause of a death is public.
        assertThat(seenBy("bob", game, GameView.PlayerView::deathCause)).containsExactly(null, null, null, "VOTE");
    }

    @Test
    void onlyThePlayerSeesTheirSpeedAndMoves() {
        Instant next = Instant.parse("2026-12-20T12:00:20Z");
        GameView game = view(GameStatus.RUNNING,
                new GameView.PlayerView("alice", "Alice", null, "villager", "VILLAGER", true, "well", null,
                        null, false, null, 2, 1, next),
                new GameView.PlayerView("carol", "Carol", null, "werewolf", "WEREWOLF", true, "well", null,
                        null, false, null, 3, 3, null));

        assertThat(seenBy("alice", game, GameView.PlayerView::speed)).containsExactly(2, null);
        assertThat(seenBy("alice", game, GameView.PlayerView::movesLeft)).containsExactly(1, null);
        assertThat(seenBy("alice", game, GameView.PlayerView::nextMoveAt)).containsExactly(next, null);
        // A werewolf's night speed would betray them, even to the other werewolves it is useless.
        assertThat(seenBy("carol", game, GameView.PlayerView::speed)).containsExactly(null, 3);
        assertThat(seenBy(null, game, GameView.PlayerView::speed)).containsExactly(2, 3);
    }

    @Test
    void theRoleOfEveryDeadPlayerIsAnnouncedToEverybody() {
        GameView game = view(GameStatus.RUNNING,
                player("alice", "VILLAGER", true, "well"),
                new GameView.PlayerView("carol", "Carol", null, "werewolf", "WEREWOLF", false, null, null,
                        GameView.LEFT, false, null),
                new GameView.PlayerView("dave", "Dave", null, "werewolf", "WEREWOLF", false, null, null,
                        "VOTE", false, null));

        assertThat(seenBy("alice", game, GameView.PlayerView::role)).containsExactly("villager", "werewolf", "werewolf");
        assertThat(seenBy("alice", game, GameView.PlayerView::team)).containsExactly("VILLAGER", "WEREWOLF", "WEREWOLF");
    }

    @Test
    void theLogIsTheSameForEverybody() {
        List<GameView.LogEntry> log = List.of(GameView.LogEntry.of(Instant.parse("2026-12-20T12:00:00Z"),
                GameView.LogEntry.GAME_STARTED, Phase.DAY, 1));
        GameView game = new GameView("g1", GameStatus.RUNNING, "village", Phase.DAY, 1, 60, null, List.of(),
                List.of(), true, Map.of(), null, null, null, "alice", Instant.parse("2026-12-20T12:00:00Z"), log);

        assertThat(game.visibleTo("alice").log()).isEqualTo(log);
        assertThat(game.visibleTo("stranger").log()).isEqualTo(log);
    }

    @Test
    void theRolesInPlayAreHiddenWhileTheGameRunsIfTheCompositionIsHidden() {
        Map<String, Integer> inPlay = Map.of("villager", 2, "werewolf", 1);
        GameView shown = new GameView("g1", GameStatus.RUNNING, "village", Phase.DAY, 1, 60, null, List.of(),
                List.of(), true, inPlay, null, null, null, "alice", Instant.parse("2026-12-20T12:00:00Z"));
        GameView hidden = new GameView("g1", GameStatus.RUNNING, "village", Phase.DAY, 1, 60, null, List.of(),
                List.of(), false, inPlay, null, null, null, "alice", Instant.parse("2026-12-20T12:00:00Z"));
        GameView over = new GameView("g1", GameStatus.ENDED, "village", Phase.DAY, 1, 60, null, List.of(),
                List.of(), false, inPlay, "VILLAGER", List.of(), null, "alice", Instant.parse("2026-12-20T12:00:00Z"));

        assertThat(shown.visibleTo("alice").rolesInPlay()).isEqualTo(inPlay);
        assertThat(hidden.visibleTo("alice").rolesInPlay()).isNull();
        assertThat(hidden.visibleTo("alice").compositionVisible()).isFalse();
        assertThat(hidden.visibleTo(null).rolesInPlay()).isEqualTo(inPlay); // dev tools
        assertThat(over.visibleTo("alice").rolesInPlay()).isEqualTo(inPlay);
    }
}
