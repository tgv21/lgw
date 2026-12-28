package com.lgw.backend.core;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Connection settings of the socket to the core.
 *
 * @param host           host of the core (default {@code localhost})
 * @param port           port of the core, given as a program argument
 * @param connectTimeout maximum time to open the connection
 * @param responseTimeout maximum time to wait for the core to answer a command
 * @param reconnect      delays between reconnection attempts once the connection is lost
 */
@Validated
@ConfigurationProperties(prefix = "lgw.core")
public record CoreProperties(
        @DefaultValue("localhost") @NotBlank String host,
        @NotNull @Min(1) @Max(65535) Integer port,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("10s") Duration responseTimeout,
        @DefaultValue Reconnect reconnect) {

    /** The constructor Spring binds the properties to (the record has two constructors). */
    @ConstructorBinding
    public CoreProperties {
    }

    /** Connection settings with the default reconnection delays. */
    public CoreProperties(String host, Integer port, Duration connectTimeout, Duration responseTimeout) {
        this(host, port, connectTimeout, responseTimeout, new Reconnect(Duration.ofSeconds(1), Duration.ofSeconds(30)));
    }

    /**
     * Exponential backoff: the delay starts at {@code initialDelay} and doubles after each
     * failed attempt, up to {@code maxDelay}.
     */
    public record Reconnect(
            @DefaultValue("1s") Duration initialDelay,
            @DefaultValue("30s") Duration maxDelay) {
    }
}
