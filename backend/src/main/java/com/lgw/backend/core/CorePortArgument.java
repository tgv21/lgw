package com.lgw.backend.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the positional port argument of the program into the {@code lgw.core.port} property.
 *
 * <p>{@code java -jar lgw-backend.jar 9000} is equivalent to
 * {@code java -jar lgw-backend.jar --lgw.core.port=9000}. Every other argument is kept as is.
 */
public final class CorePortArgument {

    public static final String PROPERTY = "lgw.core.port";

    private CorePortArgument() {
    }

    /**
     * @param args the raw program arguments
     * @return the arguments, with the positional port rewritten as {@code --lgw.core.port=<port>}
     * @throws IllegalArgumentException if a positional argument is not a valid TCP port,
     *                                  or if more than one is given
     */
    public static String[] normalize(String[] args) {
        if (args == null) {
            return new String[0];
        }
        List<String> result = new ArrayList<>(args.length);
        boolean portSeen = false;
        for (String arg : args) {
            if (arg == null || arg.startsWith("-")) {
                if (arg != null) {
                    result.add(arg);
                }
                continue;
            }
            if (portSeen) {
                throw new IllegalArgumentException("Only one core port can be given, got another: '" + arg + "'");
            }
            result.add("--" + PROPERTY + "=" + parsePort(arg));
            portSeen = true;
        }
        return result.toArray(String[]::new);
    }

    static int parsePort(String value) {
        int port;
        try {
            port = Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Core port must be a number, got '" + value + "'", e);
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Core port must be between 1 and 65535, got " + port);
        }
        return port;
    }
}
