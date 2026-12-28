package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Who wins, and when: a game is over as soon as a single side, or nobody, is left alive. Only the team of the
 * players matters here, never what they are.
 */
final class VictoryRules {

    private VictoryRules() {
    }

    /**
     * The winners of a team are all its players, dead or alive; a {@link Team#SOLO} player wins alone; the
     * winners of a couple are its members, dead or alive. When nobody is alive any more (several players died
     * at once), the game ends in a draw: no winning team, no winner.
     *
     * @param players every player of the game, in configuration order
     * @return the result, empty while several sides have living players
     */
    static Optional<GameResult> evaluate(GameId gameId, Collection<Player> players) {
        Set<Object> aliveSides = new HashSet<>();
        Player survivor = null;
        for (Player player : players) {
            if (player.isAlive()) {
                aliveSides.add(sideOf(player));
                survivor = player;
            }
        }
        if (survivor == null) {
            return Optional.of(new GameResult(gameId, null, List.of()));
        }
        if (aliveSides.size() > 1) {
            return Optional.empty();
        }
        return Optional.of(new GameResult(gameId, survivor.team(), winnersWith(survivor, players)));
    }

    private static List<PlayerId> winnersWith(Player survivor, Collection<Player> players) {
        return switch (survivor.team()) {
            case SOLO -> List.of(survivor.id());
            case COUPLE -> survivor.couple().orElseThrow().members();
            default -> players.stream()
                    .filter(player -> player.team() == survivor.team())
                    .map(Player::id)
                    .toList();
        };
    }

    /**
     * @return what the player plays for: their team, themselves for {@link Team#SOLO}, their couple for
     *         {@link Team#COUPLE}
     */
    private static Object sideOf(Player player) {
        return switch (player.team()) {
            case SOLO -> player.id();
            case COUPLE -> player.couple().orElseThrow();
            default -> player.team();
        };
    }
}
