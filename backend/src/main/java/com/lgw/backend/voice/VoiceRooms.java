package com.lgw.backend.voice;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Proximity voice: keeps everybody in the right voice channel ("room").
 *
 * <p>After each change (lobby, game, somebody joining or leaving voice), compares the {@link VoicePlan} with where
 * everybody is, and moves the differences. Whatever was missed or failed is thus caught up by the next pass.
 *
 * <p>A room only exists while somebody is in it (the hub excepted). The rooms of the games belong to groups, not to
 * places: a group keeps the room where most of it already is, and a room about to be left serves a group that needs one
 * rather than being deleted. Only the players in the hub or in a room made here are moved:
 * joining the hub is how a player agrees to it.
 *
 * <p>Everything runs on a single thread, which owns the state.
 */
class VoiceRooms implements VoiceServer.Listener, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(VoiceRooms.class);

    private static final Duration MOVE_TIMEOUT = Duration.ofSeconds(20);
    private static final Duration RETRY_DELAY = Duration.ofSeconds(10);
    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(6);

    private final VoiceServer server;
    private final Supplier<VoicePlan> planner;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("voice-rooms").daemon().factory());
    private final AtomicBoolean refreshPending = new AtomicBoolean();
    private final AtomicBoolean retryPending = new AtomicBoolean();

    private boolean ready;
    /** Room of each user in voice, in any channel of the server. */
    private final Map<String, String> locations = new HashMap<>();
    /** Room of each lobby, by lobby id. */
    private final Map<String, String> lobbyRooms = new LinkedHashMap<>();
    /** Rooms of the groups of players, of all the games. */
    private final Set<String> groupRooms = new LinkedHashSet<>();
    /** Rooms found at the start, left by a backend that stopped: deleted once empty. */
    private final Set<String> leftovers = new HashSet<>();

    VoiceRooms(VoiceServer server, Supplier<VoicePlan> planner) {
        this.server = server;
        this.planner = planner;
    }

    void start() {
        server.start(this);
    }

    /** Something changed: puts everybody in the right room, soon. Returns at once. */
    void refresh() {
        if (refreshPending.compareAndSet(false, true)) {
            run(() -> {
                refreshPending.set(false);
                reconcile();
            });
        }
    }

    @Override
    public void onReady(Map<String, String> found, Set<String> foundLeftovers) {
        run(() -> {
            if (!ready) {
                // Only once: later, the unknown rooms are those of a newer version running next to this one.
                leftovers.addAll(foundLeftovers);
            }
            ready = true;
            locations.clear();
            locations.putAll(found);
        });
        refresh();
    }

    @Override
    public void onMoved(String user, String room) {
        run(() -> {
            if (room == null) {
                locations.remove(user);
            } else {
                locations.put(user, room);
            }
        });
        refresh();
    }

    @Override
    public void onRoomDeleted(String room) {
        run(() -> forget(room));
        refresh();
    }

    /** Sends everybody back to the hub and deletes the rooms: the games are lost with the backend. */
    @Override
    public void close() {
        CompletableFuture<Void> closed = new CompletableFuture<>();
        run(() -> {
            if (ready) {
                ready = false;
                Set<String> rooms = new HashSet<>(groupRooms);
                rooms.addAll(lobbyRooms.values());
                String hub = server.hub();
                Map<String, String> targets = new HashMap<>();
                locations.forEach((user, room) -> {
                    if (rooms.contains(room)) {
                        targets.put(user, hub);
                    }
                });
                move(targets);
                rooms.stream().filter(this::isEmpty).forEach(this::delete);
            }
        }, closed);
        try {
            closed.get(CLOSE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException e) {
            log.warn("Voice: the channels could not all be deleted, the next start will do it");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        worker.shutdownNow();
        server.close();
    }

    private void reconcile() {
        if (!ready) {
            return;
        }
        VoicePlan plan = planner.get();
        String hub = server.hub();

        Set<String> rooms = new HashSet<>(groupRooms);
        rooms.addAll(lobbyRooms.values());
        rooms.add(hub);
        Set<String> present = new HashSet<>();
        locations.forEach((user, room) -> {
            if (rooms.contains(room)) {
                present.add(user);
            }
        });

        Map<String, String> targets = new LinkedHashMap<>();
        present.forEach(user -> targets.put(user, hub));
        plan.lobbies().forEach((lobbyId, lobby) -> {
            if (!lobbyRooms.containsKey(lobbyId) && lobby.members().stream().anyMatch(present::contains)) {
                attempt(() -> lobbyRooms.put(lobbyId, server.createLobbyRoom(lobby.hostName())));
            }
            String room = lobbyRooms.get(lobbyId);
            for (String member : lobby.members()) {
                if (present.contains(member)) {
                    // Without a room (its creation failed), they wait where they are.
                    targets.put(member, room == null ? locations.get(member) : room);
                }
            }
        });
        assignGroups(plan.groups(), present, targets);
        targets.entrySet().removeIf(entry -> entry.getValue().equals(locations.get(entry.getKey())));
        move(targets);
        deleteEmptyRooms();
    }

    /** Gives a room to each group with somebody in voice, moving as few players as possible. */
    private void assignGroups(List<Set<String>> planned, Set<String> present, Map<String, String> targets) {
        List<Set<String>> groups = new ArrayList<>();
        for (Set<String> group : planned) {
            Set<String> members = new LinkedHashSet<>(group);
            members.retainAll(present);
            if (!members.isEmpty()) {
                groups.add(members);
            }
        }

        record Match(Set<String> group, String room, long already) {
        }
        List<Match> matches = new ArrayList<>();
        for (Set<String> group : groups) {
            for (String room : groupRooms) {
                long already = group.stream().filter(member -> room.equals(locations.get(member))).count();
                if (already > 0) {
                    matches.add(new Match(group, room, already));
                }
            }
        }
        matches.sort(Comparator.comparingLong(Match::already).reversed());
        Set<String> free = new LinkedHashSet<>(groupRooms);
        Set<Set<String>> assigned = new HashSet<>();
        for (Match match : matches) {
            if (free.contains(match.room()) && assigned.add(match.group())) {
                free.remove(match.room());
                match.group().forEach(member -> targets.put(member, match.room()));
            }
        }

        for (Set<String> group : groups) {
            if (assigned.contains(group)) {
                continue;
            }
            // An empty room first: in the others, the newcomers could hear those about to leave.
            String room = free.stream().filter(this::isEmpty).findFirst()
                    .orElseGet(() -> free.stream().findFirst().orElse(null));
            if (room == null) {
                String[] created = new String[1];
                attempt(() -> {
                    created[0] = server.createGroupRoom();
                    groupRooms.add(created[0]);
                });
                room = created[0];
            } else {
                free.remove(room);
            }
            for (String member : group) {
                targets.put(member, room == null ? locations.get(member) : room);
            }
        }
    }

    /** Moves each user to their room, all at once, and waits for Discord to answer. */
    private void move(Map<String, String> targets) {
        Map<String, CompletableFuture<Boolean>> moves = new LinkedHashMap<>();
        targets.forEach((user, room) -> attempt(() -> moves.put(user, server.move(user, room))));
        long deadline = System.nanoTime() + MOVE_TIMEOUT.toNanos();
        moves.forEach((user, move) -> {
            try {
                if (move.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)) {
                    locations.put(user, targets.get(user));
                } else {
                    locations.remove(user);
                }
            } catch (ExecutionException | TimeoutException e) {
                move.cancel(true);
                failed(e instanceof ExecutionException ? e.getCause() : e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private void deleteEmptyRooms() {
        Set<String> rooms = new LinkedHashSet<>(lobbyRooms.values());
        rooms.addAll(groupRooms);
        rooms.addAll(leftovers);
        rooms.stream().filter(this::isEmpty).forEach(this::delete);
    }

    private void delete(String room) {
        attempt(() -> {
            server.delete(room);
            forget(room);
        });
    }

    private void forget(String room) {
        lobbyRooms.values().remove(room);
        groupRooms.remove(room);
        leftovers.remove(room);
        locations.values().removeIf(room::equals);
    }

    private boolean isEmpty(String room) {
        return !locations.containsValue(room);
    }

    /** One failure does not prevent the rest; everything is tried again a little later. */
    private void attempt(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            failed(e);
        }
    }

    private void failed(Throwable e) {
        log.warn("Voice: Discord refused or did not answer: {}", e.toString());
        if (!worker.isShutdown() && retryPending.compareAndSet(false, true)) {
            try {
                worker.schedule(() -> {
                    retryPending.set(false);
                    refresh();
                }, RETRY_DELAY.toMillis(), TimeUnit.MILLISECONDS);
            } catch (RejectedExecutionException closing) {
                // Shutting down.
            }
        }
    }

    private void run(Runnable task) {
        run(task, new CompletableFuture<>());
    }

    /** @param done completed once the task has run, or if it never will */
    private void run(Runnable task, CompletableFuture<Void> done) {
        try {
            worker.execute(() -> {
                attempt(task);
                done.complete(null);
            });
        } catch (RejectedExecutionException e) {
            // Shutting down.
            done.complete(null);
        }
    }
}
