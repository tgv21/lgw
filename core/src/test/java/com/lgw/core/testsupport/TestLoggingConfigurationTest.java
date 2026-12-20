package com.lgw.core.testsupport;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.UUID;
import java.util.logging.ConsoleHandler;
import java.util.logging.FileHandler;
import java.util.logging.Handler;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertTrue;

class TestLoggingConfigurationTest {

    private static Handler[] rootHandlers() {
        return Logger.getLogger("").getHandlers();
    }

    @Test
    void logsGoToAFileAndNotToTheConsole() {
        assertTrue(Arrays.stream(rootHandlers()).anyMatch(FileHandler.class::isInstance));
        assertTrue(Arrays.stream(rootHandlers()).noneMatch(ConsoleHandler.class::isInstance));
    }

    @Test
    void coreLogsEndUpInTheTemporaryFile() throws IOException {
        String marker = "marker-" + UUID.randomUUID();

        System.getLogger("com.lgw.core.test").log(System.Logger.Level.DEBUG, marker);

        String content = Files.readString(TestLoggingConfiguration.logFile(), StandardCharsets.UTF_8);
        assertTrue(content.contains(marker), "marker not found in " + TestLoggingConfiguration.logFile());
    }
}
