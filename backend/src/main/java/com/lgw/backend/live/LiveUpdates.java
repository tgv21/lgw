package com.lgw.backend.live;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Pushes the state of lobbies and games to the browsers with Server-Sent Events, instead of letting them poll.
 *
 * <p>A browser subscribes to a topic (the list of lobbies, a lobby or a game) and gets a stream of events:
 * <ul>
 *   <li>{@value #UPDATE}: the whole state as JSON, as the REST API answers it to this viewer. Sent at once on
 *       subscription, then after each change of the topic ({@link #publish});</li>
 *   <li>{@value #GONE}: the lobby or the game no longer exists; the stream ends.</li>
 * </ul>
 * Each subscriber computes its own state ({@code snapshot}), so a player only receives what they may see. A
 * comment line is sent every {@code heartbeat} to keep the connection open through proxies; a stream ends after
 * {@code timeout}, and the browser opens a new one.
 *
 * <p>Every send goes through a single thread, in order: a subscriber never receives an older state after a newer
 * one. Several changes of a topic in a row are sent as one update.
 */
public class LiveUpdates implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(LiveUpdates.class);

    /** Event carrying the state of the topic. */
    public static final String UPDATE = "update";
    /** Event telling that the topic no longer exists; the stream ends after it. */
    public static final String GONE = "gone";

    /** The list of the open lobbies: changes with any lobby. */
    public static final String LOBBIES_TOPIC = "lobbies";

    public static String lobbyTopic(String lobbyId) {
        return "lobby:" + lobbyId;
    }

    public static String gameTopic(String gameId) {
        return "game:" + gameId;
    }

    private record Subscription(String topic, SseEmitter emitter, Supplier<? extends Optional<?>> snapshot,
                                Runnable onClose) {
    }

    private static final Runnable NOTHING = () -> {
    };

    private final Map<String, Set<Subscription>> topics = new ConcurrentHashMap<>();
    /** Topics with a change waiting to be sent. */
    private final Set<String> pending = ConcurrentHashMap.newKeySet();
    private final ExecutorService sender = Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("live-updates").factory());
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("live-heartbeat").daemon().factory());
    private final Duration timeout;

    /**
     * @param timeout   how long a stream stays open; the browser then opens a new one
     * @param heartbeat time between two keep-alive comments
     */
    public LiveUpdates(Duration timeout, Duration heartbeat) {
        this.timeout = timeout;
        this.heartbeat.scheduleAtFixedRate(() -> run(this::pingAll),
                heartbeat.toMillis(), heartbeat.toMillis(), TimeUnit.MILLISECONDS);
    }

    /**
     * Opens a stream on {@code topic}.
     *
     * @param snapshot the state to send to this subscriber, or empty if the topic no longer exists
     */
    public SseEmitter subscribe(String topic, Supplier<? extends Optional<?>> snapshot) {
        return subscribe(topic, snapshot, NOTHING);
    }

    /**
     * Same as {@link #subscribe(String, Supplier)}; {@code onClose} runs once when the stream ends (the browser
     * went away, timeout, topic gone, shutdown excepted). It must return quickly.
     */
    public SseEmitter subscribe(String topic, Supplier<? extends Optional<?>> snapshot, Runnable onClose) {
        return subscribe(topic, snapshot, onClose, new SseEmitter(timeout.toMillis()));
    }

    /** Same as {@link #subscribe(String, Supplier)} with a given emitter (tests). */
    SseEmitter subscribe(String topic, Supplier<? extends Optional<?>> snapshot, SseEmitter emitter) {
        return subscribe(topic, snapshot, NOTHING, emitter);
    }

    /** Same as {@link #subscribe(String, Supplier, Runnable)} with a given emitter (tests). */
    SseEmitter subscribe(String topic, Supplier<? extends Optional<?>> snapshot, Runnable onClose,
                         SseEmitter emitter) {
        Subscription subscription = new Subscription(topic, emitter, snapshot, onClose);
        topics.computeIfAbsent(topic, key -> ConcurrentHashMap.newKeySet()).add(subscription);
        emitter.onCompletion(() -> remove(subscription));
        emitter.onError(e -> remove(subscription));
        emitter.onTimeout(() -> {
            remove(subscription);
            emitter.complete();
        });
        run(() -> push(subscription));
        return emitter;
    }

    /** {@code topic} changed: sends its new state to its subscribers. */
    public void publish(String topic) {
        if (!topics.containsKey(topic) || !pending.add(topic)) {
            return; // nobody listens, or an update is already on its way
        }
        run(() -> {
            pending.remove(topic);
            topics.getOrDefault(topic, Set.of()).forEach(this::push);
        });
    }

    /** Something shown in every lobby and every game changed: sends their state to all who follow one. */
    public void publishLobbiesAndGames() {
        topics.keySet().stream()
                .filter(topic -> topic.startsWith(lobbyTopic("")) || topic.startsWith(gameTopic("")))
                .forEach(this::publish);
    }

    /** Number of open streams on {@code topic}. */
    public int subscribers(String topic) {
        return topics.getOrDefault(topic, Set.of()).size();
    }

    @Override
    public void close() {
        heartbeat.shutdownNow();
        sender.shutdownNow();
        topics.values().forEach(subscriptions -> subscriptions.forEach(s -> s.emitter().complete()));
        topics.clear();
    }

    private void push(Subscription subscription) {
        Optional<?> state;
        try {
            state = subscription.snapshot().get();
        } catch (RuntimeException e) {
            log.warn("Cannot compute the state of {}", subscription.topic(), e);
            return;
        }
        try {
            if (state.isPresent()) {
                subscription.emitter().send(SseEmitter.event().name(UPDATE).data(state.get(), MediaType.APPLICATION_JSON));
            } else {
                subscription.emitter().send(SseEmitter.event().name(GONE).data(subscription.topic()));
                remove(subscription);
                subscription.emitter().complete();
            }
        } catch (IOException | IllegalStateException e) {
            // The browser went away: Spring completes the emitter, which removes the subscription.
            remove(subscription);
        }
    }

    private void pingAll() {
        topics.values().forEach(subscriptions -> subscriptions.forEach(subscription -> {
            try {
                subscription.emitter().send(SseEmitter.event().comment("ping"));
            } catch (IOException | IllegalStateException e) {
                remove(subscription);
            }
        }));
    }

    private void remove(Subscription subscription) {
        boolean[] removed = {false};
        topics.computeIfPresent(subscription.topic(), (topic, subscriptions) -> {
            removed[0] = subscriptions.remove(subscription);
            return subscriptions.isEmpty() ? null : subscriptions;
        });
        if (removed[0]) {
            try {
                subscription.onClose().run();
            } catch (RuntimeException e) {
                log.warn("The end of a stream of {} could not be handled", subscription.topic(), e);
            }
        }
    }

    private void run(Runnable task) {
        try {
            sender.execute(task);
        } catch (RejectedExecutionException e) {
            // Shutting down.
        }
    }
}
