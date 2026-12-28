package com.lgw.core.session;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.GameTime;
import com.lgw.core.game.Game;
import com.lgw.core.game.MarksReport;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.GameUpdate;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Consumer;

/**
 * Runs one game in its own thread.
 *
 * <p>Events are submitted from any thread and queued; the game thread processes them one by one,
 * in submission order, so the {@link Game} itself never needs synchronization. The day/night switches
 * are queued the same way, by the {@link PhaseScheduler}, every phase duration; when the players skip a phase, the next
 * one lasts its full duration from there. When the game is over
 * (or the session is stopped), the thread notifies the end, runs the termination callback and exits.
 */
public final class GameSession implements Runnable {

    private static final System.Logger LOG = System.getLogger(GameSession.class.getName());

    private sealed interface Task permits Process, Stop, PhaseTick, SuccessionTimeout, ReportMarks {
    }

    private record ReportMarks() implements Task {
    }

    /** @param timer the timer it comes from: a tick of a timer replaced since is ignored */
    private record PhaseTick(int timer) implements Task {
    }

    /** @param timer the timer it comes from, as for {@link PhaseTick} */
    private record SuccessionTimeout(int timer) implements Task {
    }

    private record Process(GameEvent event) implements Task {
    }

    private record Stop() implements Task {
    }

    private final Game game;
    private final GameListener listener;
    private final Consumer<GameSession> onTermination;
    private final PhaseScheduler phaseScheduler;
    private final BlockingQueue<Task> tasks = new LinkedBlockingQueue<>();
    private final Object submissionLock = new Object();
    private boolean acceptingEvents = true;
    /** The running phase timer and its number; confined to the game thread. */
    private PhaseScheduler.Cancellable phaseTicks;
    private int phaseTimer;
    /** The time left to the dead mayor to name their successor, {@code null} most of the time; same confinement. */
    private PhaseScheduler.Cancellable successionTimeout;
    private int successionTimer;
    private volatile Thread thread;
    private volatile boolean ended;

    /**
     * @param game          the game to run
     * @param listener      notified of everything happening in the game
     * @param onTermination  called from the game thread right before it exits
     * @param phaseScheduler triggers the day/night switches
     */
    public GameSession(Game game, GameListener listener, Consumer<GameSession> onTermination,
                       PhaseScheduler phaseScheduler) {
        this.game = Objects.requireNonNull(game, "game");
        this.listener = Objects.requireNonNull(listener, "listener");
        this.onTermination = Objects.requireNonNull(onTermination, "onTermination");
        this.phaseScheduler = Objects.requireNonNull(phaseScheduler, "phaseScheduler");
    }

    public GameId gameId() {
        return game.id();
    }

    /**
     * Starts the dedicated game thread, named {@code game-<id>}.
     */
    public synchronized void start() {
        if (thread != null) {
            throw new IllegalStateException("session " + gameId() + " already started");
        }
        thread = Thread.ofPlatform().name("game-" + gameId()).start(this);
    }

    /**
     * Queues an event for the game thread.
     *
     * @return {@code false} if the game no longer accepts events (over or stopped)
     */
    public boolean submit(GameEvent event) {
        Objects.requireNonNull(event, "event");
        synchronized (submissionLock) {
            if (!acceptingEvents) {
                return false;
            }
            tasks.add(new Process(event));
            return true;
        }
    }

    /**
     * Queues a request for the marks of the werewolves: they are reported to the listener after every
     * event submitted before.
     *
     * @return {@code false} if the game no longer accepts requests (over or stopped)
     */
    public boolean requestMarks() {
        synchronized (submissionLock) {
            if (!acceptingEvents) {
                return false;
            }
            tasks.add(new ReportMarks());
            return true;
        }
    }

    /**
     * Asks the game thread to stop without a winner (core shutdown). Pending events are rejected.
     */
    public void stop() {
        synchronized (submissionLock) {
            if (acceptingEvents) {
                tasks.add(new Stop());
            }
        }
    }

    /**
     * Waits for the game thread to exit.
     *
     * @return {@code true} if the thread is terminated (or was never started)
     */
    public boolean awaitTermination(Duration timeout) throws InterruptedException {
        Thread current = thread;
        if (current == null) {
            return true;
        }
        current.join(timeout);
        return !current.isAlive();
    }

    /**
     * @return whether the game reached its end with a winner ({@code false} while running or if stopped)
     */
    public boolean hasEnded() {
        return ended;
    }

    public boolean isRunning() {
        Thread current = thread;
        return current != null && current.isAlive();
    }

    @Override
    public void run() {
        try {
            notifySafely(() -> listener.onGameStarted(game.start()));
            List<GameUpdate> couple = game.drawCouple();
            if (!couple.isEmpty()) {
                notifySafely(() -> listener.onGameUpdated(game.id(), couple));
            }
            startPhaseTimer();
            processUntilOverOrStopped();
            closeSubmissions();
            rejectPendingEvents();
            game.result().ifPresent(result -> {
                ended = true;
                notifySafely(() -> listener.onGameEnded(result));
            });
        } catch (InterruptedException e) {
            closeSubmissions();
            Thread.currentThread().interrupt();
        } finally {
            stopPhaseTimer();
            stopSuccessionTimer();
            onTermination.accept(this);
        }
    }

    /** The current phase lasts its full duration from now, whatever is left of the previous timer. */
    private void startPhaseTimer() {
        stopPhaseTimer();
        int timer = ++phaseTimer;
        phaseTicks = phaseScheduler.schedule(() -> enqueue(new PhaseTick(timer)), game.currentPhaseDuration());
    }

    private void stopPhaseTimer() {
        if (phaseTicks != null) {
            phaseTicks.cancel();
            phaseTicks = null;
        }
    }

    /** Starts the timer when a succession opens, stops it once there is a successor. It does not depend on the phases. */
    private void updateSuccessionTimer() {
        if (!game.isSuccessionOpen()) {
            stopSuccessionTimer();
        } else if (successionTimeout == null) {
            int timer = ++successionTimer;
            successionTimeout = phaseScheduler.schedule(() -> enqueue(new SuccessionTimeout(timer)),
                    Game.SUCCESSION_DURATION);
        }
    }

    private void stopSuccessionTimer() {
        if (successionTimeout != null) {
            successionTimeout.cancel();
            successionTimeout = null;
        }
    }

    /** Called by the scheduler thread: the switch itself happens on the game thread. */
    private void enqueue(Task tick) {
        synchronized (submissionLock) {
            if (acceptingEvents) {
                tasks.add(tick);
            }
        }
    }

    private void processUntilOverOrStopped() throws InterruptedException {
        while (!game.isOver()) {
            switch (tasks.take()) {
                case Process(GameEvent event) -> process(event);
                case PhaseTick(int timer) -> {
                    if (timer == phaseTimer) {
                        advancePhase();
                    }
                }
                case SuccessionTimeout(int timer) -> {
                    if (timer == successionTimer) {
                        drawSuccessor();
                    }
                }
                case ReportMarks ignored -> reportMarks();
                case Stop ignored -> {
                    return;
                }
            }
        }
    }

    private void reportMarks() {
        notifySafely(() -> listener.onMarksReported(new MarksReport(game.id(), game.time(), game.marks())));
    }

    private void advancePhase() {
        boolean tieBreak = game.isTieBreak();
        List<GameUpdate> updates = game.advancePhase();
        if (game.isTieBreak() != tieBreak) {
            // The mayor has less time than a phase to break a tie; the night then lasts its full duration.
            startPhaseTimer();
        }
        updateSuccessionTimer();
        if (!updates.isEmpty()) {
            notifySafely(() -> listener.onGameUpdated(game.id(), updates));
        }
    }

    private void drawSuccessor() {
        List<GameUpdate> updates = game.drawSuccessor();
        updateSuccessionTimer();
        if (!updates.isEmpty()) {
            notifySafely(() -> listener.onGameUpdated(game.id(), updates));
        }
    }

    private void process(GameEvent event) {
        GameTime before = game.time();
        boolean tieBreak = game.isTieBreak();
        EventOutcome outcome = game.apply(event);
        if (!game.time().equals(before) || game.isTieBreak() != tieBreak) {
            // Every living player wanted to skip the phase, or the mayor broke a tie.
            startPhaseTimer();
        }
        updateSuccessionTimer();
        if (outcome.accepted()) {
            notifySafely(() -> listener.onEventAccepted(game.id(), event, outcome.updates()));
        } else {
            notifySafely(() -> listener.onEventRejected(game.id(), event, outcome.reason()));
        }
    }

    private void closeSubmissions() {
        synchronized (submissionLock) {
            acceptingEvents = false;
        }
    }

    /** Events queued after the end were never applied: tell the listener. Requests are still answered. */
    private void rejectPendingEvents() {
        Task task;
        while ((task = tasks.poll()) != null) {
            switch (task) {
                case Process(GameEvent event) ->
                        notifySafely(() -> listener.onEventRejected(game.id(), event, "game is over"));
                case ReportMarks ignored -> reportMarks();
                case PhaseTick ignored -> {
                }
                case SuccessionTimeout ignored -> {
                }
                case Stop ignored -> {
                }
            }
        }
    }

    /** A failing listener must never break the game thread. */
    private void notifySafely(Runnable notification) {
        try {
            notification.run();
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "listener failed in game " + game.id(), e);
        }
    }
}
