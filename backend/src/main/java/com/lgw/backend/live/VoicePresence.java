package com.lgw.backend.live;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Who is in the voice channels of the game on Discord, as shown to the players. Unknown while the proximity voice is
 * off, or not connected to Discord yet. Says nothing of the channel: it would tell who is with whom.
 */
public class VoicePresence {

    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();
    /** {@code null}: unknown. */
    private volatile Set<String> connected;

    /** Those of {@code players} who are in voice, in the same order; {@code null} if unknown. */
    public List<String> among(Collection<String> players) {
        Set<String> now = connected;
        return now == null ? null : players.stream().filter(now::contains).toList();
    }

    /** Everybody in voice from now on; the listeners are told if it changed. */
    public synchronized void update(Set<String> players) {
        if (players.equals(connected)) {
            return;
        }
        connected = Set.copyOf(players);
        changeListeners.forEach(Runnable::run);
    }

    /** {@code listener} must return quickly. */
    public void addChangeListener(Runnable listener) {
        changeListeners.add(listener);
    }
}
