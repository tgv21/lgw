package com.lgw.core.testsupport;

import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.logging.LogManager;

/**
 * Sends the logs of the test runs to a temporary file instead of the console.
 *
 * <p>Registered through {@code META-INF/services}, so it applies to every JUnit launcher (Maven,
 * IDE...) before any test runs. The file is overwritten at each run: see {@link #logFile()}.
 */
public final class TestLoggingConfiguration implements LauncherSessionListener {

    static final String CONFIGURATION = "/logging-test.properties";

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        apply();
    }

    public static void apply() {
        try (InputStream configuration = TestLoggingConfiguration.class.getResourceAsStream(CONFIGURATION)) {
            if (configuration == null) {
                throw new IllegalStateException("missing test resource " + CONFIGURATION);
            }
            LogManager.getLogManager().readConfiguration(configuration);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot load " + CONFIGURATION, e);
        }
    }

    /**
     * @return the file receiving the logs of the tests
     */
    public static Path logFile() {
        return Path.of(System.getProperty("java.io.tmpdir"), "lgw-core-tests.log");
    }
}
