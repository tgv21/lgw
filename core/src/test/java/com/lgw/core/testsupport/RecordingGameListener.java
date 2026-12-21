package com.lgw.core.testsupport;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.GameResult;
import com.lgw.core.game.GameStart;
import com.lgw.core.game.MarksReport;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Role;
import com.lgw.core.session.GameListener;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Thread-safe {@link GameListener} recording every notification, with blocking await helpers.
 */
public final class RecordingGameListener implements GameListener {

    public sealed interface Notification {
        GameId gameId();
    }

    public record Started(GameStart start) implements Notification {
        @Override
        public GameId gameId() {
            return start.gameId();
        }

        public Map<PlayerId, Team> teams() {
            return start.teams();
        }

        public Map<PlayerId, Role> roles() {
            return start.roles();
        }

        public Map<PlayerId, String> positions() {
            return start.positions();
        }
    }

    public record Accepted(GameId gameId, GameEvent event, List<GameUpdate> updates) implements Notification {
    }

    public record Updated(GameId gameId, List<GameUpdate> updates) implements Notification {
    }

    public record Rejected(GameId gameId, GameEvent event, String reason) implements Notification {
    }

    public record Marks(MarksReport report) implements Notification {
        @Override
        public GameId gameId() {
            return report.gameId();
        }
    }

    public record Ended(GameResult result) implements Notification {
        @Override
        public GameId gameId() {
            return result.gameId();
        }
    }

    private final List<Notification> notifications = new ArrayList<>();

    @Override
    public void onGameStarted(GameStart start) {
        record(new Started(start));
    }

    @Override
    public void onEventAccepted(GameId gameId, GameEvent event, List<GameUpdate> updates) {
        record(new Accepted(gameId, event, updates));
    }

    @Override
    public void onEventRejected(GameId gameId, GameEvent event, String reason) {
        record(new Rejected(gameId, event, reason));
    }

    @Override
    public void onMarksReported(MarksReport report) {
        record(new Marks(report));
    }

    @Override
    public void onGameUpdated(GameId gameId, List<GameUpdate> updates) {
        record(new Updated(gameId, updates));
    }

    @Override
    public void onGameEnded(GameResult result) {
        record(new Ended(result));
    }

    private synchronized void record(Notification notification) {
        notifications.add(notification);
        notifyAll();
    }

    public synchronized List<Notification> notifications() {
        return List.copyOf(notifications);
    }

    public synchronized List<Notification> notificationsOf(GameId gameId) {
        return notifications.stream().filter(n -> n.gameId().equals(gameId)).toList();
    }

    public Started awaitStarted(GameId gameId) {
        return await(Started.class, n -> n.gameId().equals(gameId));
    }

    public Ended awaitEnded(GameId gameId) {
        return await(Ended.class, n -> n.gameId().equals(gameId));
    }

    /**
     * Waits until the given game has at least {@code count} notifications.
     */
    public synchronized List<Notification> awaitCount(GameId gameId, int count) {
        long deadline = System.nanoTime() + Await.DEFAULT_TIMEOUT.toNanos();
        while (notificationsOf(gameId).size() < count) {
            waitUntil(deadline, count + " notifications for " + gameId + ", got " + notificationsOf(gameId));
        }
        return notificationsOf(gameId);
    }

    public synchronized <T extends Notification> T await(Class<T> type, Predicate<T> predicate) {
        long deadline = System.nanoTime() + Await.DEFAULT_TIMEOUT.toNanos();
        while (true) {
            Optional<T> match = notifications.stream()
                    .filter(type::isInstance)
                    .map(type::cast)
                    .filter(predicate)
                    .findFirst();
            if (match.isPresent()) {
                return match.get();
            }
            waitUntil(deadline, type.getSimpleName() + " notification, got " + notifications);
        }
    }

    private void waitUntil(long deadline, String description) {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) {
            throw new AssertionError("timed out waiting for " + description);
        }
        try {
            wait(Math.max(1, Duration.ofNanos(remaining).toMillis()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted", e);
        }
    }
}
