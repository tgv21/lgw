package com.lgw.backend.deploy;

import com.lgw.backend.game.GameService;
import com.lgw.backend.game.GameStatus;
import com.lgw.backend.lobby.LobbyService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.stereotype.Component;

/**
 * {@code GET /actuator/activity}: what this backend still holds in memory. The deployment script stops an old
 * version once it holds nothing any more (see {@code deploy/README.md}). Not forwarded by the frontend's nginx:
 * only reachable from the backend's container (or its port).
 */
@Component
@Endpoint(id = "activity")
public class ActivityEndpoint {

    /**
     * @param version the version of this backend ({@code lgw.version}), empty if none
     * @param lobbies the lobbies still open: waiting for players, or whose game is running
     * @param games   the games still running
     * @param idle    whether stopping this backend would interrupt nobody: no lobby and no game
     */
    public record Activity(String version, int lobbies, long games, boolean idle) {

        Activity(String version, int lobbies, long games) {
            this(version, lobbies, games, lobbies == 0 && games == 0);
        }
    }

    private final LobbyService lobbies;
    private final GameService games;
    private final String version;

    public ActivityEndpoint(LobbyService lobbies, GameService games, @Value("${lgw.version:}") String version) {
        this.lobbies = lobbies;
        this.games = games;
        this.version = version;
    }

    @ReadOperation
    public Activity activity() {
        long running = games.listGames().stream().filter(game -> game.status() == GameStatus.RUNNING).count();
        return new Activity(version, lobbies.list().size(), running);
    }
}
