package com.lgw.backend.role;

import com.lgw.backend.core.CoreCommandSender;
import com.lgw.backend.core.CoreEventListener;
import com.lgw.backend.core.CoreUnavailableException;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The roles, stored by the backend so the lobbies and the frontend get them without asking the core each time.
 *
 * <p>The roles live in the core. Each time the backend connects to the core, it downloads them
 * ({@code LIST_ROLES}) and replaces its copy, which stays available while the core is unreachable. If it was
 * never loaded, the first read loads it.
 */
public class RoleService implements CoreEventListener {

    private static final Logger log = LoggerFactory.getLogger(RoleService.class);

    private final CoreCommandSender sender;
    private final Duration responseTimeout;

    /** The stored roles, by name, sorted by name. Replaced as a whole by each refresh. */
    private volatile Map<String, GameRole> roles;

    /** {@code LIST_ROLES} sent and not answered yet, in sending order (answers carry no id). Guarded by itself. */
    private final Deque<CompletableFuture<List<GameRole>>> pending = new ArrayDeque<>();

    public RoleService(CoreCommandSender sender, Duration responseTimeout) {
        this.sender = sender;
        this.responseTimeout = responseTimeout;
    }

    /** Every role, sorted by name. Loads them from the core if they were never loaded. */
    public List<GameRole> listRoles() {
        Map<String, GameRole> current = roles;
        return List.copyOf((current != null ? current : refresh()).values());
    }

    /** The stored role, without asking the core. Non-blocking. */
    public Optional<GameRole> findStored(String name) {
        Map<String, GameRole> current = roles;
        return current == null ? Optional.empty() : Optional.ofNullable(current.get(name));
    }

    public boolean isLoaded() {
        return roles != null;
    }

    /**
     * Downloads the roles from the core and replaces the stored copy.
     *
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public Map<String, GameRole> refresh() {
        CompletableFuture<List<GameRole>> result = new CompletableFuture<>();
        try {
            // Queue and send together, so the queue order is the order the core answers in.
            synchronized (pending) {
                pending.addLast(result);
                sender.send(new CoreCommand.ListRoles());
            }
            Map<String, GameRole> loaded = new LinkedHashMap<>();
            await(result).forEach(role -> loaded.put(role.name(), role));
            roles = java.util.Collections.unmodifiableMap(loaded);
            log.info("Loaded {} role(s) from the core: {}", loaded.size(), loaded.keySet());
            return roles;
        } catch (IOException e) {
            throw new CoreUnavailableException("Cannot reach the core: " + e.getMessage(), e);
        } finally {
            synchronized (pending) {
                pending.remove(result);
            }
        }
    }

    // --- Messages from the core (reader thread) ---

    @Override
    public void onCoreConnected() {
        // Must not block the reader thread, which is the one that will read the answer.
        Thread.ofVirtual().name("role-refresh").start(() -> {
            try {
                refresh();
            } catch (RuntimeException e) {
                log.warn("Cannot load the roles from the core: {}", e.getMessage());
            }
        });
    }

    @Override
    public void onEvent(CoreEvent event) {
        if (event instanceof CoreEvent.RoleList list) {
            CompletableFuture<List<GameRole>> next;
            synchronized (pending) {
                next = pending.pollFirst();
            }
            if (next != null) {
                next.complete(list.roles() == null ? List.of() : list.roles().stream().map(GameRole::from).toList());
            }
        }
    }

    @Override
    public void onCoreDisconnected(String reason) {
        CoreUnavailableException failure = new CoreUnavailableException("connection to core lost (" + reason + ")");
        synchronized (pending) {
            pending.forEach(future -> future.completeExceptionally(failure));
            pending.clear();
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
