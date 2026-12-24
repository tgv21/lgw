package com.lgw.core.protocol;

/**
 * {@code PLAYER_KILLED}: a player died (administration kill, ability of another player, vote, love...).
 *
 * @param gameId   the game
 * @param playerId the dead player
 * @param killerId the player whose ability killed them, {@code null} when no single player killed them
 *                 (administration kill, werewolves, vote, love); the assassin, hunter, Kira or white werewolf
 *                 for {@code ASSASSIN}, {@code HUNTER}, {@code KIRA} or {@code WHITE_WEREWOLF}
 * @param cause    why the player died: {@code ADMIN}, {@code WEREWOLVES}, {@code VOTE}, {@code ASSASSIN},
 *                 {@code LOVE}, {@code HUNTER}, {@code KIRA} or {@code WHITE_WEREWOLF}
 * @param infected whether the dead player had been infected (joined the werewolves during the game)
 */
public record PlayerKilledMessage(String gameId, String playerId, String killerId, String cause, boolean infected)
        implements OutgoingMessage {

    /**
     * The death of a player who was never infected.
     */
    public PlayerKilledMessage(String gameId, String playerId, String killerId, String cause) {
        this(gameId, playerId, killerId, cause, false);
    }
}
