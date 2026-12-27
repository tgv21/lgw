package com.lgw.backend.game;

import java.util.Map;
import java.util.Set;

/**
 * Who hears whom in a running game (proximity voice): each player is in exactly one group.
 *
 * @param gameId the game
 * @param inPlay the players by zone: one per occupied place for the living, and one for each dead player whose corpse is
 *               still on the map (they see nothing, and may be brought back to life) and each dead hunter who may still
 *               shoot. A place always has the same zone,
 *               which tells who stayed and who moved
 * @param dead   the other dead players, who see the whole map
 */
public record VoiceGroups(String gameId, Map<String, Set<String>> inPlay, Set<String> dead) {
}
