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
import java.util.function.Consumer;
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
 * places: the players who stay on a place keep their room and those who move change, but a group going together to an
 * empty place takes its room along, and a room about to be left serves a group that needs one rather than being
 * deleted. Only the players in the hub or in a room made here are moved:
 * joining the hub is how a player agrees to it.
 *
 * <p>Everything runs on a single thread, which owns the state.
 */
class VoiceRooms implements VoiceServer.Listener, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(VoiceRooms.class);

    /** Zone of a room whose group is gone. */
    private static final String NO_ZONE = "";
    private static final Duration MOVE_TIMEOUT = Duration.ofSeconds(20);
    private static final Duration RETRY_DELAY = Duration.ofSeconds(10);
    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(6);

    private final VoiceServer server;
    private final Supplier<VoicePlan> planner;
    private final Consumer<Set<String>> presence;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("voice-rooms").daemon().factory());
    private final AtomicBoolean refreshPending = new AtomicBoolean();
    private final AtomicBoolean retryPending = new AtomicBoolean();

    private boolean ready;
    /** Room the players join by themselves, {@code null} until the first pass. */
    private String hub;
    /** Room of each user in voice, in any channel of the server. */
    private final Map<String, String> locations = new HashMap<>();
    /** Room of each lobby, by lobby id. */
    private final Map<String, String> lobbyRooms = new LinkedHashMap<>();
    /** Rooms of the groups of players, of all the games, with the zone of each one (see {@link VoicePlan#groups}). */
    private final Map<String, String> groupRooms = new LinkedHashMap<>();
    /** Rooms found at the start, left by a backend that stopped: deleted once empty. */
    private final Set<String> leftovers = new HashSet<>();

    /** @param presence receives the users in the hub or in a room made here, after each change */
    VoiceRooms(VoiceServer server, Supplier<VoicePlan> planner, Consumer<Set<String>> presence) {
        this.server = server;
        this.planner = planner;
        this.presence = presence;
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
            // At once: a pass may first wait for Discord.
            announcePresence();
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
                Set<String> rooms = new HashSet<>(groupRooms.keySet());
                rooms.addAll(lobbyRooms.values());
                hub = server.hub();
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
        hub = server.hub();
        Set<String> present = present();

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
        announcePresence();
    }

    /** The users in the hub or in a room made here. */
    private Set<String> present() {
        Set<String> rooms = new HashSet<>(groupRooms.keySet());
        rooms.addAll(lobbyRooms.values());
        rooms.add(hub);
        Set<String> present = new HashSet<>();
        locations.forEach((user, room) -> {
            if (rooms.contains(room)) {
                present.add(user);
            }
        });
        return present;
    }

    private void announcePresence() {
        if (hub != null) {
            presence.accept(present());
        }
    }

    /**
     * Gives a room to each group with somebody in voice. The room of a zone stays with the zone, so those who stay keep
     * it and those who move change rooms. A group in a zone without a room takes the one its members leave behind, when
     * nobody stays there.
     */
    private void assignGroups(Map<String, Set<String>> planned, Set<String> present, Map<String, String> targets) {
        Map<String, Set<String>> waiting = new LinkedHashMap<>();
        planned.forEach((zone, group) -> {
            Set<String> members = new LinkedHashSet<>(group);
            members.retainAll(present);
            if (!members.isEmpty()) {
                waiting.put(zone, members);
            }
        });

        Set<String> free = new LinkedHashSet<>();
        groupRooms.forEach((room, zone) -> {
            Set<String> group = waiting.remove(zone);
            if (group == null) {
                free.add(room);
            } else {
                group.forEach(member -> targets.put(member, room));
            }
        });

        record Match(String zone, String room, long already) {
        }
        List<Match> matches = new ArrayList<>();
        waiting.forEach((zone, group) -> free.forEach(room -> {
            long already = group.stream().filter(member -> room.equals(locations.get(member))).count();
            if (already > 0) {
                matches.add(new Match(zone, room, already));
            }
        }));
        matches.sort(Comparator.comparingLong(Match::already).reversed());
        for (Match match : matches) {
            if (free.contains(match.room()) && waiting.containsKey(match.zone())) {
                free.remove(match.room());
                groupRooms.put(match.room(), match.zone());
                waiting.remove(match.zone()).forEach(member -> targets.put(member, match.room()));
            }
        }

        waiting.forEach((zone, group) -> {
            // An empty room first: in the others, the newcomers could hear those about to leave.
            String reused = free.stream().filter(this::isEmpty).findFirst()
                    .orElseGet(() -> free.stream().findFirst().orElse(null));
            if (reused != null) {
                free.remove(reused);
                groupRooms.put(reused, zone);
                group.forEach(member -> targets.put(member, reused));
                return;
            }
            // Without a room (its creation failed), they wait where they are.
            group.forEach(member -> targets.put(member, locations.get(member)));
            attempt(() -> {
                String created = server.createGroupRoom();
                groupRooms.put(created, zone);
                group.forEach(member -> targets.put(member, created));
            });
        });
        // Left by its zone and not reused: whoever comes back to the zone gets another room.
        free.forEach(room -> groupRooms.put(room, NO_ZONE));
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
        rooms.addAll(groupRooms.keySet());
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
