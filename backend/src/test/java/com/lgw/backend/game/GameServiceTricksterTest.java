package com.lgw.backend.game;

import static org.assertj.core.api.Assertions.assertThat;

import com.lgw.backend.core.CoreEventListener;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import com.lgw.backend.map.MapService;
import com.lgw.backend.testsupport.FakeCore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The trickster werewolf, the places that grow, and the size of the teams, as the backend follows them. */
class GameServiceTricksterTest {

    private static final List<String> PLAYERS = List.of("tom", "ann", "bob", "kim");
    private static final Map<String, String> ROLE_OF = Map.of("tom", "trickster_werewolf", "ann", "villager",
            "bob", "villager", "kim", "kira");
    private static final Map<String, String> TEAM_OF = Map.of("tom", "WEREWOLF", "ann", "VILLAGER",
            "bob", "VILLAGER", "kim", "SOLO");
    private static final Map<String, String> POSITIONS = Map.of("tom", "well", "ann", "barn", "bob", "barn",
            "kim", "well");

    private final FakeCore core = new FakeCore();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC);
    private final MapService maps = new MapService(core, Duration.ofMillis(500));
    private final GameService service = new GameService(core, maps, Duration.ofMillis(500), clock, () -> "g1");

    {
        core.listen(List.<CoreEventListener>of(maps, service));
    }

    @AfterEach
    void stopFakeCore() {
        core.close();
    }

    private GameView startGame(boolean compositionVisible, boolean teamsVisible) {
        core.script = command -> switch (command) {
            case CoreCommand.CreateGame create -> List.of(new CoreEvent.GameCreated(create.gameId(), "hamlet", ROLE_OF,
                    TEAM_OF, POSITIONS, "DAY", 1, 60));
            case CoreCommand.UseAbility use when "TELEPORT".equals(use.ability()) -> List.of(
                    new CoreEvent.PlayerTeleported(use.gameId(), use.playerId(), "ann", "barn", "chapel"),
                    new CoreEvent.PlayerTeleported(use.gameId(), use.playerId(), "bob", "barn", "well"),
                    new CoreEvent.PlaceScattered(use.gameId(), use.playerId(), use.place()));
            default -> List.of();
        };
        return service.createGame("hamlet", PLAYERS, Map.of("trickster_werewolf", 1, "villager", 2, "kira", 1), 60, 20,
                null, null, compositionVisible, teamsVisible);
    }

    private static GameView.PlayerView player(GameView game, String id) {
        return game.players().stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
    }

    private static List<GameView.LogEntry> entries(GameView game, String type) {
        return game.log().stream().filter(entry -> type.equals(entry.type())).toList();
    }

    @Test
    void thePlayersOfThePlaceAreToldWhereTheyLandedAndNobodyElse() throws Exception {
        startGame(true, false);
        core.push(new CoreEvent.PhaseChanged("g1", "NIGHT", 1));

        GameView answer = service.useAbility("g1", "tom", "TELEPORT", null, null, null, "barn");

        GameView ann = answer.visibleTo("ann");
        assertThat(player(ann, "ann").position()).isEqualTo("chapel");
        assertThat(entries(ann, GameView.LogEntry.TELEPORTED)).singleElement()
                .satisfies(entry -> assertThat(entry.place()).isEqualTo("chapel"));
        // Not by whom, and it is not one of her moves.
        assertThat(ann.secrets()).isEmpty();
        assertThat(player(ann, "ann").nextMoveAt()).isNull();
        // Bob is only told about himself, Kim about nobody, and the trickster does not learn where Ann landed.
        assertThat(entries(answer.visibleTo("bob"), GameView.LogEntry.TELEPORTED)).singleElement()
                .satisfies(entry -> assertThat(entry.place()).isEqualTo("well"));
        assertThat(entries(answer.visibleTo("kim"), GameView.LogEntry.TELEPORTED)).isEmpty();
        assertThat(answer.visibleTo("bob").departures()).isEmpty();
        GameView tom = answer.visibleTo("tom");
        assertThat(player(tom, "ann").position()).isNull();
        assertThat(entries(tom, GameView.LogEntry.TELEPORTED)).isEmpty();
        assertThat(tom.secrets().get("tom").teleports()).containsExactly(new GameView.PlaceUse(1, "barn"));
    }

    @Test
    void aFullPlaceIsNoLongerOnceEveryPlaceGainedASeat() throws Exception {
        maps.refresh();
        startGame(true, false);
        assertThat(service.getGame("g1").fullPlaces()).contains("barn");

        core.push(new CoreEvent.PhaseChanged("g1", "DAY", 3), new CoreEvent.PlacesEnlarged("g1", 1));

        GameView game = service.getGame("g1").visibleTo("tom");
        assertThat(service.getGame("g1").fullPlaces()).doesNotContain("barn");
        assertThat(game.extraCapacity()).isEqualTo(1);
        assertThat(entries(game, GameView.LogEntry.PLACES_ENLARGED)).singleElement()
                .satisfies(entry -> assertThat(entry.count()).isEqualTo(1));
    }

    @Test
    void aHiddenCompositionMayStillTellTheSizeOfTheTeams() throws Exception {
        startGame(false, true);
        assertThat(service.getGame("g1").visibleTo("ann").rolesInPlay()).isNull();
        assertThat(service.getGame("g1").visibleTo("ann").teamsInPlay())
                .isEqualTo(Map.of("VILLAGER", 2, "WEREWOLF", 1, "SOLO", 1));

        core.push(new CoreEvent.PlayerKilled("g1", "bob", null, "VOTE"));

        assertThat(service.getGame("g1").visibleTo("ann").teamsInPlay())
                .isEqualTo(Map.of("VILLAGER", 1, "WEREWOLF", 1, "SOLO", 1));
    }

    @Test
    void theSizeOfTheTeamsIsHiddenWithTheCompositionByDefault() throws Exception {
        startGame(false, false);

        assertThat(service.getGame("g1").visibleTo("ann").teamsInPlay()).isNull();
    }
}
