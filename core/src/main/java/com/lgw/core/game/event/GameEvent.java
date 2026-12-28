package com.lgw.core.game.event;

/**
 * An external event submitted to a game (a role uses its ability, a player moves, an admin kills a
 * player...). The game, as the referee, decides whether it is applied.
 */
public sealed interface GameEvent permits KillPlayerEvent, MovePlayerEvent, UseAbilityEvent, SendCoupleMessageEvent,
        SkipPhaseEvent, BreakTieEvent, NameSuccessorEvent, RemoveCorpseEvent {
}
