package com.lgw.core.map;

/**
 * A vertex of the map graph.
 *
 * @param name     unique name of the place, used as its identifier
 * @param capacity maximum number of (living) players the place can hold at once
 */
public record MapNode(String name, int capacity) {
}
