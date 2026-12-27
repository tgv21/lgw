package com.lgw.backend.game;

import java.util.List;
import java.util.Set;

/**
 * Who hears whom in a running game (proximity voice): each player is in exactly one group.
 *
 * @param inPlay the living players, one group per occupied place, and alone each dead player whose corpse is still on
 *               the map (they see nothing, and may be brought back to life)
 * @param dead   the other dead players, who see the whole map
 */
public record VoiceGroups(List<Set<String>> inPlay, Set<String> dead) {
}
