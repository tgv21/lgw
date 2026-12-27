package com.lgw.backend.voice;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * The voice channels ("rooms") of the Discord server, as {@link VoiceRooms} needs them. Players and rooms are named by
 * their Discord id. The calls may block and throw a {@link RuntimeException} when Discord refuses or does not answer.
 */
interface VoiceServer extends AutoCloseable {

    /** What happens on the server. Called on any thread: must return quickly. */
    interface Listener {

        /**
         * Connected, or connected again after losing the events.
         *
         * @param locations room of each user in voice, in any channel of the server
         * @param leftovers rooms this application made (perhaps another running version of it), this one excepted
         */
        void onReady(Map<String, String> locations, Set<String> leftovers);

        /** {@code user} is now in {@code room}, {@code null} if they left the voice channels. */
        void onMoved(String user, String room);

        void onRoomDeleted(String room);
    }

    /** Connects in the background; {@link Listener#onReady} follows. */
    void start(Listener listener);

    /** The room the players join by themselves, created if it does not exist. */
    String hub();

    /** Creates the room of a lobby: seen by everybody, nobody joins it by themselves. */
    String createLobbyRoom(String hostName);

    /** Creates a hidden room named with a random UUID. */
    String createGroupRoom();

    /** @return {@code false} if the user is no longer in voice */
    CompletableFuture<Boolean> move(String user, String room);

    /** Deletes the room, if it still exists and is still among those of the game. */
    void delete(String room);

    @Override
    void close();
}
