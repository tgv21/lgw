package com.lgw.backend.map;

/** No map set with this name. → 404 */
public class MapNotFoundException extends RuntimeException {

    public MapNotFoundException(String name) {
        super("Unknown map: " + name);
    }
}
