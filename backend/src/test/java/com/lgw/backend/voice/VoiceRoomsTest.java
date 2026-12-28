package com.lgw.backend.voice;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The rooms follow the plan, with few channels and few moves. */
class VoiceRoomsTest {

    private static final String HUB = "hub";

    /** A Discord server in memory, which tells its events like the real one. */
    private static final class FakeServer implements VoiceServer {
        final Map<String, String> locations = new HashMap<>();
        /** The channels made by the bot: id → kind. */
        final Map<String, String> rooms = new LinkedHashMap<>();
        final List<String> moves = new ArrayList<>();
        Set<String> leftovers = Set.of();
        boolean creationFails;
        int created;
        Listener listener;

        @Override
        public synchronized void start(Listener listener) {
            this.listener = listener;
            leftovers.forEach(room -> rooms.put(room, "leftover"));
            listener.onReady(Map.copyOf(locations), leftovers);
        }

        synchronized void join(String user, String room) {
            locations.put(user, room);
            listener.onMoved(user, room);
        }

        synchronized void quit(String user) {
            locations.remove(user);
            listener.onMoved(user, null);
        }

        @Override
        public String hub() {
            return HUB;
        }

        @Override
        public synchronized String createLobbyRoom(String hostName) {
            return create("lobby " + hostName);
        }

        @Override
        public synchronized String createGroupRoom() {
            return create("group");
        }

        private String create(String kind) {
            if (creationFails) {
                throw new IllegalStateException("no channel left");
            }
            String id = "r" + ++created;
            rooms.put(id, kind);
            return id;
        }

        @Override
        public synchronized CompletableFuture<Boolean> move(String user, String room) {
            if (!locations.containsKey(user)) {
                return CompletableFuture.completedFuture(false);
            }
            assertThat(room.equals(HUB) || rooms.containsKey(room)).isTrue();
            moves.add(user);
            locations.put(user, room);
            listener.onMoved(user, room);
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public synchronized void delete(String room) {
            assertThat(locations).doesNotContainValue(room);
            rooms.remove(room);
            listener.onRoomDeleted(room);
        }

        @Override
        public void close() {
        }

        synchronized String roomOf(String user) {
            return locations.get(user);
        }

        synchronized long count(String kind) {
            return rooms.values().stream().filter(kind::equals).count();
        }
    }

    private final FakeServer server = new FakeServer();
    private volatile VoicePlan plan = new VoicePlan(Map.of(), Map.of());
    /** Those told to be in voice; {@code null} until something is known. */
    private volatile Set<String> presence;
    private volatile CountDownLatch passes = new CountDownLatch(0);
    private final VoiceRooms rooms = new VoiceRooms(server, () -> {
        passes.countDown();
        return plan;
    }, now -> presence = now);

    @AfterEach
    void close() {
        rooms.close();
    }

    /** Waits for whole passes: a pass has ended when the second next one starts. */
    private void settle() throws InterruptedException {
        for (int i = 0; i < 4; i++) {
            passes = new CountDownLatch(1);
            rooms.refresh();
            assertThat(passes.await(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    private void plan(Map<String, VoicePlan.LobbyRoom> lobbies, Map<String, Set<String>> groups) throws Exception {
        plan = new VoicePlan(lobbies, groups);
        settle();
    }

    /** The groups on the places 0, 1, 2… of a game; an empty group for an empty place. */
    @SafeVarargs
    private void game(Set<String>... groups) throws Exception {
        Map<String, Set<String>> byZone = new LinkedHashMap<>();
        for (int i = 0; i < groups.length; i++) {
            if (!groups[i].isEmpty()) {
                byZone.put("place " + i, groups[i]);
            }
        }
        plan(Map.of(), byZone);
    }

    private void inHub(String... users) {
        for (String user : users) {
            server.locations.put(user, HUB);
        }
        rooms.start();
    }

    @Test
    void theMembersOfALobbyGoFromTheHubToItsRoom() throws Exception {
        inHub("ana", "bob", "zoe");
        plan(Map.of("l1", new VoicePlan.LobbyRoom("Ana", Set.of("ana", "bob"))), Map.of());

        assertThat(server.rooms).containsValue("lobby Ana").hasSize(1);
        assertThat(server.roomOf("ana")).isEqualTo(server.roomOf("bob")).isNotEqualTo(HUB);
        assertThat(server.roomOf("zoe")).isEqualTo(HUB);

        // Somebody leaves the lobby, then the lobby closes.
        plan(Map.of("l1", new VoicePlan.LobbyRoom("Ana", Set.of("ana"))), Map.of());
        assertThat(server.roomOf("bob")).isEqualTo(HUB);
        plan(Map.of(), Map.of());
        assertThat(server.roomOf("ana")).isEqualTo(HUB);
        assertThat(server.rooms).isEmpty();
    }

    @Test
    void eachGroupHasItsRoomAndTheLobbyRoomGoesAway() throws Exception {
        inHub("ana", "bob", "cat");
        plan(Map.of("l1", new VoicePlan.LobbyRoom("Ana", Set.of("ana", "bob", "cat"))), Map.of());
        game(Set.of("ana", "bob"), Set.of("cat"), Set.of("not in voice"));

        assertThat(server.roomOf("ana")).isEqualTo(server.roomOf("bob")).isNotEqualTo(server.roomOf("cat"));
        assertThat(server.rooms.values()).containsExactly("group", "group");
    }

    @Test
    void onlyThePlayerWhoMovesChangesRoomAndTheRoomsAreReused() throws Exception {
        inHub("ana", "bob", "cat", "dan");
        game(Set.of("ana", "bob", "cat"), Set.of("dan"));
        String first = server.roomOf("ana");
        server.moves.clear();

        game(Set.of("ana", "bob"), Set.of("cat", "dan"));
        assertThat(server.moves).containsExactly("cat");
        assertThat(server.roomOf("ana")).isEqualTo(first);

        game(Set.of("ana", "bob", "cat", "dan"));
        assertThat(server.rooms).hasSize(1);
        assertThat(server.created).isEqualTo(2);

        game(Set.of("ana"), Set.of("bob"), Set.of("cat"), Set.of("dan"));
        assertThat(server.rooms).hasSize(4);
        game(Set.of("ana", "bob", "cat", "dan"));
        assertThat(server.rooms).hasSize(1);
    }

    @Test
    void aRoomOnlyExistsWhileSomebodyIsInIt() throws Exception {
        inHub();
        plan(Map.of("l1", new VoicePlan.LobbyRoom("Ana", Set.of("ana"))), Map.of());
        assertThat(server.rooms).isEmpty();

        server.join("ana", HUB);
        settle();
        assertThat(server.rooms.values()).containsExactly("lobby Ana");
        server.quit("ana");
        settle();
        assertThat(server.rooms).isEmpty();

        // Back in voice during the game.
        game(Set.of("ana"));
        server.join("ana", HUB);
        settle();
        assertThat(server.rooms.values()).containsExactly("group");
        server.quit("ana");
        settle();
        assertThat(server.rooms).isEmpty();
    }

    @Test
    void whoeverMovesJoinsTheRoomOfThePlayerWhoStays() throws Exception {
        // Ana's room is the older one, and she is alone, like Bob: she is the one who changes all the same.
        inHub("ana", "bob");
        game(Set.of("ana"));
        game(Set.of("ana"), Set.of("bob"));
        String bobs = server.roomOf("bob");
        server.moves.clear();

        game(Set.of(), Set.of("ana", "bob"));
        assertThat(server.moves).containsExactly("ana");
        assertThat(server.roomOf("ana")).isEqualTo(bobs);
        assertThat(server.rooms).hasSize(1);
    }

    @Test
    void whoeverStaysBehindKeepsTheirRoomToo() throws Exception {
        inHub("ana", "bob", "cat");
        game(Set.of("ana", "cat"));
        game(Set.of("ana", "cat"), Set.of("bob"));
        server.moves.clear();
        game(Set.of("cat"), Set.of("ana", "bob"));
        assertThat(server.moves).containsExactly("ana");

        // Even when those who move are more numerous.
        server.moves.clear();
        game(Set.of("ana", "bob", "cat"));
        assertThat(server.moves).containsExactlyInAnyOrder("ana", "bob");
    }

    @Test
    void aGroupGoingToAnEmptyPlaceKeepsItsRoomUnlessSomebodyStays() throws Exception {
        inHub("ana", "bob");
        game(Set.of("ana", "bob"));
        server.moves.clear();
        game(Set.of(), Set.of("ana", "bob"));
        assertThat(server.moves).isEmpty();

        game(Set.of("ana"), Set.of("bob"));
        assertThat(server.moves).containsExactly("ana");
    }

    @Test
    void everybodyIsBackInTheHubWhenTheGameEnds() throws Exception {
        inHub("ana", "bob");
        game(Set.of("ana"), Set.of("bob"));
        game();

        assertThat(server.locations).containsOnly(Map.entry("ana", HUB), Map.entry("bob", HUB));
        assertThat(server.rooms).isEmpty();
    }

    @Test
    void aPlayerElsewhereIsLeftAloneUntilTheyJoinTheHub() throws Exception {
        server.locations.put("ana", "music");
        inHub("bob");
        game(Set.of("ana", "bob"));
        assertThat(server.roomOf("ana")).isEqualTo("music");

        server.join("ana", HUB);
        settle();
        assertThat(server.roomOf("ana")).isEqualTo(server.roomOf("bob")).isNotEqualTo(HUB);

        server.quit("bob");
        settle();
        assertThat(server.roomOf("bob")).isNull();
    }

    @Test
    void tellsWhoIsInTheRoomsOfTheGameWhateverTheRoom() throws Exception {
        server.locations.put("dan", "music");
        assertThat(presence).isNull();
        inHub("ana", "bob");
        game(Set.of("ana"));
        assertThat(presence).containsExactlyInAnyOrder("ana", "bob");

        server.quit("ana");
        server.join("dan", HUB);
        settle();
        assertThat(presence).containsExactlyInAnyOrder("bob", "dan");

        server.join("bob", "music");
        settle();
        assertThat(presence).containsExactly("dan");
    }

    @Test
    void anIntruderGoesBackToTheHub() throws Exception {
        inHub("ana");
        game(Set.of("ana"));
        server.join("admin", server.roomOf("ana"));
        settle();

        assertThat(server.roomOf("admin")).isEqualTo(HUB);
    }

    @Test
    void aRoomThatCannotBeCreatedIsTriedAgain() throws Exception {
        server.creationFails = true;
        inHub("ana");
        game(Set.of("ana"));
        assertThat(server.roomOf("ana")).isEqualTo(HUB);

        server.creationFails = false;
        settle();
        assertThat(server.roomOf("ana")).isNotEqualTo(HUB);
    }

    @Test
    void theRoomsLeftByAnotherBackendAreDeletedOnceEmpty() throws Exception {
        server.leftovers = Set.of("old1", "old2");
        server.locations.put("ana", "old1");
        inHub();
        settle();
        assertThat(server.rooms).containsOnlyKeys("old1");

        server.join("ana", HUB);
        settle();
        assertThat(server.rooms).isEmpty();
    }

    @Test
    void closingSendsEverybodyToTheHubAndDeletesTheRooms() throws Exception {
        inHub("ana", "bob");
        game(Set.of("ana"), Set.of("bob"));
        rooms.close();

        assertThat(server.locations).containsOnly(Map.entry("ana", HUB), Map.entry("bob", HUB));
        assertThat(server.rooms).isEmpty();
    }
}
