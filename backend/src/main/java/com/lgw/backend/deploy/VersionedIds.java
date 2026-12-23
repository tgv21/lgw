package com.lgw.backend.deploy;

import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Ids of the lobbies and games, prefixed with the version of the backend that holds them ({@code lgw.version}).
 *
 * <p>During a deployment several versions run side by side (see {@code deploy/README.md}): the edge router
 * sends {@code /api/lobbies/v42-…} and {@code /api/games/v42-…} to the version {@code v42}, which keeps the
 * lobby or game in memory, and everything else to the newest version. Without a version, plain UUIDs.
 */
public final class VersionedIds {

    /** A version: {@code v} then lowercase letters and digits, without {@code -} (the end of the prefix). */
    private static final Pattern VERSION = Pattern.compile("v[a-z0-9]+");

    private VersionedIds() {
    }

    /**
     * @param version {@code v} then lowercase letters and digits (e.g. {@code v202612231530}); {@code null} or
     *                blank: no prefix
     * @throws IllegalArgumentException if {@code version} has another form
     */
    public static Supplier<String> generator(String version) {
        if (version == null || version.isBlank()) {
            return () -> UUID.randomUUID().toString();
        }
        if (!VERSION.matcher(version).matches()) {
            throw new IllegalArgumentException("lgw.version must be v followed by lowercase letters and digits, got: "
                    + version);
        }
        String prefix = version + "-";
        return () -> prefix + UUID.randomUUID();
    }
}
