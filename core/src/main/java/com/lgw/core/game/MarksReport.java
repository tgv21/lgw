package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.PlayerId;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The marks of the werewolves at a given moment, as asked by the backend.
 *
 * @param gameId the game
 * @param time   the moment of the report
 * @param marks  the markers of each marked player, in player order (empty during the day)
 */
public record MarksReport(GameId gameId, GameTime time, Map<PlayerId, List<PlayerId>> marks) {

    public MarksReport {
        Objects.requireNonNull(gameId, "gameId");
        Objects.requireNonNull(time, "time");
        Map<PlayerId, List<PlayerId>> copy = new LinkedHashMap<>();
        marks.forEach((target, markers) -> copy.put(target, List.copyOf(markers)));
        marks = Collections.unmodifiableMap(copy);
    }
}
