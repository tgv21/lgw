package com.lgw.backend.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lgw.backend.core.CoreEventListener;
import com.lgw.backend.core.CoreUnavailableException;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import com.lgw.backend.testsupport.FakeCore;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class MapServiceTest {

    private final FakeCore core = new FakeCore();
    private final MapService maps = new MapService(core, Duration.ofMillis(500));

    {
        core.listen(List.<CoreEventListener>of(maps));
    }

    @AfterEach
    void stopFakeCore() {
        core.close();
    }

    private static void waitUntil(BooleanSupplier condition, String description) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Timed out waiting until " + description);
            }
            Thread.sleep(10);
        }
    }

    @Test
    void refreshDownloadsEveryMapFromTheCore() {
        maps.refresh();

        assertThat(core.commands).containsExactly(
                new CoreCommand.ListMaps(), new CoreCommand.GetMap("duo"), new CoreCommand.GetMap("hamlet"));
        assertThat(maps.isLoaded()).isTrue();
    }

    @Test
    void storedMapsAreServedWithoutAskingTheCoreAgain() {
        maps.refresh();
        int sent = core.commands.size();

        assertThat(maps.listMaps()).extracting(GameMap.MapSummary::name).containsExactly("duo", "hamlet");
        assertThat(maps.getMap("hamlet").nodes()).hasSize(4);
        assertThat(core.commands).hasSize(sent);
    }

    @Test
    void theMapKeepsEverythingTheFrontendNeeds() {
        GameMap hamlet = maps.getMap("hamlet");

        assertThat(hamlet.name()).isEqualTo("hamlet");
        assertThat(hamlet.description()).isEqualTo("A few houses around a well");
        assertThat(hamlet.playerCounts()).containsExactly(2, 3);
        assertThat(hamlet.nodes()).containsExactly(new GameMap.Node("well", 4), new GameMap.Node("barn", 2),
                new GameMap.Node("orchard", 2), new GameMap.Node("chapel", 2));
        assertThat(hamlet.edges()).contains(List.of("well", "barn"), List.of("barn", "orchard"));
        assertThat(hamlet.spawns()).containsEntry(3, List.of("barn", "orchard", "chapel"));
        assertThat(maps.listMaps()).contains(new GameMap.MapSummary("hamlet", "A few houses around a well", List.of(2, 3)));
    }

    @Test
    void theFirstReadLoadsTheMapsIfTheyWereNeverLoaded() {
        assertThat(maps.isLoaded()).isFalse();

        assertThat(maps.listMaps()).hasSize(2);

        assertThat(maps.isLoaded()).isTrue();
    }

    @Test
    void unknownMapIsNotFound() {
        assertThatThrownBy(() -> maps.getMap("atlantis"))
                .isInstanceOf(MapNotFoundException.class)
                .hasMessage("Unknown map: atlantis");
    }

    @Test
    void eachConnectionToTheCoreReloadsTheMaps() throws Exception {
        core.connect();
        waitUntil(maps::isLoaded, "the maps are loaded after the connection");
        assertThat(maps.listMaps()).hasSize(2);

        // The core restarts with a new map set.
        core.catalog = List.of(FakeCore.HAMLET, new CoreEvent.MapDetails("forest", "trees",
                List.of(new CoreEvent.MapDetails.Node("glade", 3)), List.of(), Map.of(2, List.of("glade", "glade"))));
        core.connect();

        waitUntil(() -> maps.findStored("forest").isPresent(), "the new map is stored");
        assertThat(maps.listMaps()).extracting(GameMap.MapSummary::name).containsExactly("forest", "hamlet");
        assertThat(maps.findStored("duo")).as("removed from the core, removed here").isEmpty();
    }

    @Test
    void storedMapsStayAvailableWhenTheCoreIsDown() {
        maps.refresh();

        maps.onCoreDisconnected("closed by core");
        core.script = command -> List.of(); // the core no longer answers

        assertThat(maps.getMap("duo").name()).isEqualTo("duo");
        assertThat(maps.listMaps()).hasSize(2);
    }

    @Test
    void aFailedRefreshKeepsThePreviousMaps() {
        maps.refresh();
        core.script = command -> List.of();

        assertThatThrownBy(maps::refresh).isInstanceOf(CoreUnavailableException.class);

        assertThat(maps.listMaps()).hasSize(2);
    }

    @Test
    void readingFailsWhenTheMapsWereNeverLoadedAndTheCoreIsUnreachable() {
        MapService unreachable = new MapService(command -> {
            throw new IOException("Connection refused");
        }, Duration.ofMillis(500));

        assertThatThrownBy(unreachable::listMaps)
                .isInstanceOf(CoreUnavailableException.class)
                .hasMessageContaining("Connection refused");
    }

    @Test
    void aMapListedButMissingIsSkipped() {
        core.script = command -> command instanceof CoreCommand.GetMap get && get.map().equals("duo")
                ? List.of(new CoreEvent.MapNotFound("duo", "unknown map: duo"))
                : core.answerMapQuery(command);

        maps.refresh();

        assertThat(maps.listMaps()).extracting(GameMap.MapSummary::name).containsExactly("hamlet");
    }

    @Test
    void pendingQueriesFailAtOnceWhenTheConnectionIsLost() throws Exception {
        core.script = command -> List.of();
        try (ExecutorService http = Executors.newSingleThreadExecutor()) {
            Future<?> refresh = http.submit(maps::refresh);
            waitUntil(() -> !core.commands.isEmpty(), "LIST_MAPS is sent");

            maps.onCoreDisconnected("closed by core");

            assertThatThrownBy(() -> refresh.get(200, TimeUnit.MILLISECONDS))
                    .hasCauseInstanceOf(CoreUnavailableException.class)
                    .hasMessageContaining("closed by core");
        }
    }

    @Test
    void gameMessagesAreIgnored() throws Exception {
        core.push(new CoreEvent.PlayerKilled("g1", "p1", null), new CoreEvent.GameEnded("g1", "VILLAGER", List.of()));

        assertThat(maps.isLoaded()).isFalse();
    }
}
