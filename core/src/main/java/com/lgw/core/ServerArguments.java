package com.lgw.core;

/**
 * Parses the command line: {@code lgw-core <port>}.
 */
public final class ServerArguments {

    static final String USAGE = "usage: lgw-core <port>";

    private ServerArguments() {
    }

    /**
     * @return the port to listen on, between 1 and 65535
     * @throws IllegalArgumentException if the arguments are invalid
     */
    public static int parsePort(String[] args) {
        if (args == null || args.length != 1) {
            throw new IllegalArgumentException(USAGE);
        }
        int port;
        try {
            port = Integer.parseInt(args[0].trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("port must be a number: " + args[0] + " (" + USAGE + ")");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("port must be between 1 and 65535: " + port);
        }
        return port;
    }
}
