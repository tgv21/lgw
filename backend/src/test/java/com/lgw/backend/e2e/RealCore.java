package com.lgw.backend.e2e;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The real core ({@code core/target/lgw-core.jar}), run in its own JVM for end-to-end tests.
 * Its output goes to this test's logs, prefixed with {@code [core]}.
 */
final class RealCore implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(RealCore.class);

    private final Path jar;
    private final int port;
    private Process process;

    RealCore(Path jar) throws IOException {
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException("Core jar not found: " + jar.toAbsolutePath()
                    + " (build it with `mvn -f core/pom.xml package -DskipTests`)");
        }
        this.jar = jar;
        try (ServerSocket free = new ServerSocket(0)) {
            this.port = free.getLocalPort();
        }
    }

    int port() {
        return port;
    }

    /** Starts the core and waits until it listens. */
    void start() throws IOException, InterruptedException {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        process = new ProcessBuilder(List.of(java, "-jar", jar.toAbsolutePath().toString(), String.valueOf(port)))
                .redirectErrorStream(true)
                .start();
        CountDownLatch listening = new CountDownLatch(1);
        Process started = process;
        Thread.ofVirtual().name("core-output").start(() -> {
            try (BufferedReader out = new BufferedReader(
                    new InputStreamReader(started.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = out.readLine()) != null) {
                    log.info("[core] {}", line);
                    if (line.contains("core listening on port")) {
                        listening.countDown();
                    }
                }
            } catch (IOException ignored) {
                // process ended
            }
        });
        if (!listening.await(15, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IllegalStateException("The core did not start listening on port " + port);
        }
    }

    /** Kills the core at once, like a crash: no shutdown hook, no {@code CORE_SHUTDOWN}. */
    void kill() throws InterruptedException {
        if (process != null) {
            process.destroyForcibly();
            process.waitFor(10, TimeUnit.SECONDS);
        }
    }

    @Override
    public void close() throws InterruptedException {
        kill();
    }
}
