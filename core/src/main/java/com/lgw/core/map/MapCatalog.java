package com.lgw.core.map;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Every map set known by the core, by name. Immutable, thread-safe.
 */
public final class MapCatalog {

    private final Map<String, MapDefinition> maps;

    private MapCatalog(Map<String, MapDefinition> maps) {
        this.maps = maps;
    }

    /**
     * @throws InvalidMapException if two maps share a name
     */
    public static MapCatalog of(List<MapDefinition> definitions) throws InvalidMapException {
        Map<String, MapDefinition> maps = new TreeMap<>();
        for (MapDefinition definition : definitions) {
            if (maps.putIfAbsent(definition.name(), definition) != null) {
                throw new InvalidMapException("duplicate map name: " + definition.name());
            }
        }
        return new MapCatalog(Collections.unmodifiableMap(maps));
    }

    public Optional<MapDefinition> find(String name) {
        return name == null ? Optional.empty() : Optional.ofNullable(maps.get(name));
    }

    /**
     * @return every map, sorted by name
     */
    public Collection<MapDefinition> all() {
        return maps.values();
    }

    public int size() {
        return maps.size();
    }
}
