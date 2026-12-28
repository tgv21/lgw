package com.lgw.backend.lobby;

import com.lgw.backend.auth.CurrentUser;
import com.lgw.backend.auth.DiscordUser;
import com.lgw.backend.live.VoicePresence;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/games/{id}/rematch}: the players of a game that is over gather in a new lobby with the same settings.
 *
 * <p>Under {@code /api/games} although it answers a lobby: with several versions side by side, the edge router finds the
 * backend that holds the game by the id in the path (see {@code deploy/README.md}).
 */
@RestController
public class RematchController {

    private final LobbyService lobbies;
    private final VoicePresence voice;

    public RematchController(LobbyService lobbies, VoicePresence voice) {
        this.lobbies = lobbies;
        this.voice = voice;
    }

    /** 200 with the lobby, created or joined. 403 if not a player of the game, 409 if it is still running. */
    @PostMapping("/api/games/{gameId}/rematch")
    public LobbyView rematch(@PathVariable String gameId, @CurrentUser DiscordUser user) {
        return lobbies.rematch(gameId, user).visibleTo(user.id()).withVoice(voice);
    }
}
