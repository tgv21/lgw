package com.lgw.backend.map;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Map sets the games are played on, served from the backend's copy.
 *
 * <ul>
 *   <li>{@code GET /api/maps}: every map set (name, description, supported player counts)</li>
 *   <li>{@code GET /api/maps/{name}}: a map set with its places, links and spawn points → 404 if unknown</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/maps")
public class MapController {

    private final MapService maps;

    public MapController(MapService maps) {
        this.maps = maps;
    }

    @GetMapping
    public List<GameMap.MapSummary> list() {
        return maps.listMaps();
    }

    @GetMapping("/{name}")
    public GameMap get(@PathVariable String name) {
        return maps.getMap(name);
    }
}
