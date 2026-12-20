package com.lgw.core.map.loader;

import com.lgw.core.map.InvalidMapException;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.MapDefinition;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Loads the map sets shipped with the core, from the classpath.
 *
 * <p>{@code <directory>/index.txt} lists the map files, one per line (blank lines and lines starting
 * with {@code #} are ignored). Each file is read with {@link MapDefinitionReader}.
 */
public final class MapCatalogLoader {

    /** Classpath directory of the map sets bundled in the core jar. */
    public static final String BUNDLED_DIRECTORY = "maps";

    private final MapDefinitionReader reader = new MapDefinitionReader();
    private final ClassLoader classLoader;

    public MapCatalogLoader(ClassLoader classLoader) {
        this.classLoader = Objects.requireNonNull(classLoader, "classLoader");
    }

    /**
     * @return the map sets bundled in the core
     * @throws InvalidMapException if a bundled map is missing or invalid
     */
    public static MapCatalog loadBundled() throws InvalidMapException {
        return new MapCatalogLoader(MapCatalogLoader.class.getClassLoader()).load(BUNDLED_DIRECTORY);
    }

    public MapCatalog load(String directory) throws InvalidMapException {
        List<MapDefinition> definitions = new ArrayList<>();
        for (String file : readIndex(directory)) {
            definitions.add(readMap(directory + "/" + file));
        }
        return MapCatalog.of(definitions);
    }

    private List<String> readIndex(String directory) throws InvalidMapException {
        String index = directory + "/index.txt";
        try (InputStream stream = open(index);
             BufferedReader lines = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            return lines.lines()
                    .map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .toList();
        } catch (IOException e) {
            throw new InvalidMapException("cannot read " + index, e);
        }
    }

    private MapDefinition readMap(String resource) throws InvalidMapException {
        InputStream stream = open(resource);
        try (stream) {
            return reader.read(stream);
        } catch (InvalidMapException e) {
            throw new InvalidMapException(resource + ": " + e.getMessage(), e);
        } catch (IOException e) {
            throw new InvalidMapException("cannot read " + resource, e);
        }
    }

    private InputStream open(String resource) throws InvalidMapException {
        InputStream stream = classLoader.getResourceAsStream(resource);
        if (stream == null) {
            throw new InvalidMapException("missing map resource: " + resource);
        }
        return stream;
    }
}
