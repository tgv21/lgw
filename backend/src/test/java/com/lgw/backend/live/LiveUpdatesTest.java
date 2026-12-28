package com.lgw.backend.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class LiveUpdatesTest {

    /** An emitter that keeps what it sends, as text: {@code event:update data:<state>}. */
    private static final class RecordingEmitter extends SseEmitter {
        final List<String> sent = new CopyOnWriteArrayList<>();
        volatile boolean completed;
        volatile boolean broken;

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            if (broken) {
                throw new IOException("browser gone");
            }
            StringBuilder text = new StringBuilder();
            builder.build().forEach(part -> text.append(part.getData()));
            sent.add(text.toString().replace("\n", " ").replace("data: ", "data:").trim());
        }

        @Override
        public void complete() {
            completed = true;
        }

        List<String> updates() {
            return sent.stream().filter(s -> s.startsWith("event:")).toList();
        }
    }

    private final LiveUpdates live = new LiveUpdates(Duration.ofMinutes(1), Duration.ofMinutes(1));

    @AfterEach
    void close() {
        live.close();
    }

    @Test
    void sendsTheStateAtOnceThenAfterEachChange() {
        AtomicReference<String> state = new AtomicReference<>("v1");
        RecordingEmitter emitter = new RecordingEmitter();
        live.subscribe("game:g1", () -> Optional.of(state.get()), emitter);
        await().until(() -> emitter.updates().size() == 1);

        state.set("v2");
        live.publish("game:g1");
        live.publish("game:other"); // nobody listens

        await().until(() -> emitter.updates().size() == 2);
        assertThat(emitter.updates()).containsExactly("event:update data:v1", "event:update data:v2");
        assertThat(live.subscribers("game:g1")).isEqualTo(1);
    }

    @Test
    void whatIsShownInEveryLobbyAndGameIsSentToTheirSubscribersOnly() throws Exception {
        List<RecordingEmitter> emitters = List.of(new RecordingEmitter(), new RecordingEmitter(), new RecordingEmitter());
        List<String> topics = List.of(LiveUpdates.lobbyTopic("l1"), LiveUpdates.gameTopic("g1"),
                LiveUpdates.LOBBIES_TOPIC);
        for (int i = 0; i < topics.size(); i++) {
            live.subscribe(topics.get(i), () -> Optional.of("state"), emitters.get(i));
        }
        await().until(() -> emitters.stream().allMatch(emitter -> emitter.updates().size() == 1));

        live.publishLobbiesAndGames();

        await().until(() -> emitters.get(0).updates().size() == 2 && emitters.get(1).updates().size() == 2);
        assertThat(emitters.get(2).updates()).hasSize(1);
    }

    @Test
    void eachSubscriberGetsItsOwnState() {
        RecordingEmitter alice = new RecordingEmitter();
        RecordingEmitter bob = new RecordingEmitter();
        live.subscribe("game:g1", () -> Optional.of("seen by alice"), alice);
        live.subscribe("game:g1", () -> Optional.of("seen by bob"), bob);

        live.publish("game:g1");

        await().until(() -> alice.updates().size() == 2 && bob.updates().size() == 2);
        assertThat(alice.updates()).allMatch(s -> s.endsWith("seen by alice"));
        assertThat(bob.updates()).allMatch(s -> s.endsWith("seen by bob"));
    }

    @Test
    void tellsWhenTheTopicIsGoneAndEndsTheStream() {
        AtomicReference<Optional<String>> state = new AtomicReference<>(Optional.of("lobby"));
        RecordingEmitter emitter = new RecordingEmitter();
        live.subscribe("lobby:l1", state::get, emitter);
        await().until(() -> emitter.updates().size() == 1);

        state.set(Optional.empty());
        live.publish("lobby:l1");

        await().until(() -> emitter.completed);
        assertThat(emitter.updates().getLast()).isEqualTo("event:gone data:lobby:l1");
        assertThat(live.subscribers("lobby:l1")).isZero();
    }

    @Test
    void forgetsABrowserThatWentAway() {
        RecordingEmitter emitter = new RecordingEmitter();
        live.subscribe("game:g1", () -> Optional.of("state"), emitter);
        await().until(() -> emitter.updates().size() == 1);

        emitter.broken = true;
        live.publish("game:g1");

        await().until(() -> live.subscribers("game:g1") == 0);
    }

    @Test
    void saysOnceWhenAStreamEnds() throws Exception {
        AtomicInteger closed = new AtomicInteger();
        RecordingEmitter emitter = new RecordingEmitter();
        live.subscribe("lobby:l1", () -> Optional.of("state"), closed::incrementAndGet, emitter);
        await().until(() -> emitter.updates().size() == 1);
        assertThat(closed.get()).isZero();

        emitter.broken = true;
        live.publish("lobby:l1");
        await().until(() -> live.subscribers("lobby:l1") == 0);
        live.publish("lobby:l1");
        Thread.sleep(100);

        assertThat(closed.get()).isEqualTo(1);
    }

    @Test
    void mergesChangesThatComeTogether() throws Exception {
        AtomicInteger reads = new AtomicInteger();
        RecordingEmitter emitter = new RecordingEmitter();
        live.subscribe("game:g1", () -> {
            reads.incrementAndGet();
            sleep();
            return Optional.of("state");
        }, emitter);

        for (int i = 0; i < 20; i++) {
            live.publish("game:g1");
        }

        await().until(() -> emitter.updates().size() >= 2);
        Thread.sleep(200);
        assertThat(reads.get()).isLessThan(5); // the first state, then at most a couple of merged updates
    }

    @Test
    void keepsTheConnectionOpenWithComments() {
        try (LiveUpdates fast = new LiveUpdates(Duration.ofMinutes(1), Duration.ofMillis(50))) {
            RecordingEmitter emitter = new RecordingEmitter();
            fast.subscribe("game:g1", () -> Optional.of("state"), emitter);

            await().until(() -> emitter.sent.stream().anyMatch(s -> s.startsWith(":ping")));
        }
    }

    private static void sleep() {
        try {
            Thread.sleep(20);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
