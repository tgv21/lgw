package com.lgw.backend.map;

import com.lgw.backend.core.CoreCommandSender;
import com.lgw.backend.core.CoreEventListener;
import com.lgw.backend.core.CoreUnavailableException;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The map sets, stored by the backend so the frontend gets them without asking the core each time.
 *
 * <p>The map sets live in the core (bundled JSON files). Each time the backend connects to the core, it
 * downloads them ({@code LIST_MAPS}, then {@code GET_MAP} for each one) and replaces its copy. The copy
 * stays available while the core is unreachable. If it was never loaded, the first read loads it.
 */
public class MapService implements CoreEventListener {

    private static final Logger log = LoggerFactory.getLogger(MapService.class);

    private final CoreCommandSender sender;
    private final Duration responseTimeout;

    /** The stored map sets, by name, sorted by name. Replaced as a whole by each refresh. */
    private volatile Map<String, GameMap> maps;
    private final ReentrantLock refreshLock = new ReentrantLock();

    /** {@code LIST_MAPS} sent and not answered yet, in sending order (answers carry no id). Guarded by itself. */
    private final Deque<CompletableFuture<List<CoreEvent.MapList.MapSummary>>> pendingLists = new ArrayDeque<>();
    /** {@code GET_MAP} sent and not answered yet, by map name. */
    private final Map<String, List<CompletableFuture<GameMap>>> pendingDetails = new ConcurrentHashMap<>();

    public MapService(CoreCommandSender sender, Duration responseTimeout) {
        this.sender = sender;
        this.responseTimeout = responseTimeout;
    }

    /** Every map set, sorted by name. Loads them from the core if they were never loaded. */
    public List<GameMap.MapSummary> listMaps() {
        return loadedMaps().values().stream().map(GameMap::summary).toList();
    }

    /**
     * @throws MapNotFoundException     if there is no such map set
     * @throws CoreUnavailableException if the maps were never loaded and the core cannot be reached
     */
    public GameMap getMap(String name) {
        GameMap map = loadedMaps().get(name);
        if (map == null) {
            throw new MapNotFoundException(name);
        }
        return map;
    }

    /** The stored map set, without asking the core. Non-blocking: safe on the reader thread. */
    public Optional<GameMap> findStored(String name) {
        Map<String, GameMap> current = maps;
        return current == null ? Optional.empty() : Optional.ofNullable(current.get(name));
    }

    public boolean isLoaded() {
        return maps != null;
    }

    /**
     * Downloads every map set from the core and replaces the stored copy.
     *
     * @return the new map sets
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public Map<String, GameMap> refresh() {
        refreshLock.lock();
        try {
            List<CoreEvent.MapList.MapSummary> summaries = listFromCore();
            Map<String, GameMap> loaded = new LinkedHashMap<>();
            for (CoreEvent.MapList.MapSummary summary : summaries) {
                try {
                    loaded.put(summary.name(), detailsFromCore(summary.name()));
                } catch (MapNotFoundException e) {
                    log.warn("Map {} listed by the core but not found: skipped", summary.name());
                }
            }
            maps = java.util.Collections.unmodifiableMap(loaded);
            log.info("Loaded {} map(s) from the core: {}", loaded.size(), loaded.keySet());
            return maps;
        } finally {
            refreshLock.unlock();
        }
    }

    // --- Messages from the core (reader thread) ---

    @Override
    public void onCoreConnected() {
        // Must not block the reader thread, which is the one that will read the answers.
        Thread.ofVirtual().name("map-refresh").start(() -> {
            try {
                refresh();
            } catch (RuntimeException e) {
                log.warn("Cannot load the maps from the core: {}", e.getMessage());
            }
        });
    }

    @Override
    public void onEvent(CoreEvent event) {
        switch (event) {
            case CoreEvent.MapList list -> {
                CompletableFuture<List<CoreEvent.MapList.MapSummary>> pending;
                synchronized (pendingLists) {
                    pending = pendingLists.pollFirst();
                }
                if (pending != null) {
                    pending.complete(list.maps() == null ? List.of() : list.maps());
                }
            }
            case CoreEvent.MapDetails details -> completeDetails(details.name(),
                    future -> future.complete(GameMap.from(details)));
            case CoreEvent.MapNotFound notFound -> completeDetails(notFound.map(),
                    future -> future.completeExceptionally(new MapNotFoundException(notFound.map())));
            default -> {
                // Game messages: not for this service.
            }
        }
    }

    @Override
    public void onCoreDisconnected(String reason) {
        CoreUnavailableException failure = new CoreUnavailableException("connection to core lost (" + reason + ")");
        synchronized (pendingLists) {
            pendingLists.forEach(future -> future.completeExceptionally(failure));
            pendingLists.clear();
        }
        pendingDetails.values().forEach(futures -> futures.forEach(future -> future.completeExceptionally(failure)));
    }

    private Map<String, GameMap> loadedMaps() {
        Map<String, GameMap> current = maps;
        return current != null ? current : refresh();
    }

    private List<CoreEvent.MapList.MapSummary> listFromCore() {
        CompletableFuture<List<CoreEvent.MapList.MapSummary>> result = new CompletableFuture<>();
        try {
            // Queue and send together, so the queue order is the order the core answers in.
            synchronized (pendingLists) {
                pendingLists.addLast(result);
                sender.send(new CoreCommand.ListMaps());
            }
            return await(result);
        } catch (IOException e) {
            throw new CoreUnavailableException("Cannot reach the core: " + e.getMessage(), e);
        } finally {
            synchronized (pendingLists) {
                pendingLists.remove(result);
            }
        }
    }

    private GameMap detailsFromCore(String name) {
        CompletableFuture<GameMap> result = new CompletableFuture<>();
        pendingDetails.computeIfAbsent(name, n -> new java.util.concurrent.CopyOnWriteArrayList<>()).add(result);
        try {
            sender.send(new CoreCommand.GetMap(name));
            return await(result);
        } catch (IOException e) {
            throw new CoreUnavailableException("Cannot reach the core: " + e.getMessage(), e);
        } finally {
            List<CompletableFuture<GameMap>> waiting = pendingDetails.get(name);
            if (waiting != null) {
                waiting.remove(result);
            }
        }
    }

    private void completeDetails(String name, java.util.function.Consumer<CompletableFuture<GameMap>> completion) {
        if (name == null) {
            return;
        }
        List<CompletableFuture<GameMap>> waiting = pendingDetails.get(name);
        if (waiting != null) {
            new ArrayList<>(waiting).forEach(completion);
        }
    }

    private <T> T await(CompletableFuture<T> result) {
        try {
            return result.get(responseTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new CoreUnavailableException("The core did not answer within " + responseTimeout.toMillis() + "ms");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CoreUnavailableException("Interrupted while waiting for the core", e);
        }
    }
}
