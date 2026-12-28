package com.lgw.backend;

import com.lgw.backend.core.CorePortArgument;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point of the backend.
 *
 * <p>The port of the core socket is given as a program argument, either positionally
 * ({@code java -jar lgw-backend.jar 9000}) or as a Spring property
 * ({@code --lgw.core.port=9000}).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class LgwBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(LgwBackendApplication.class, CorePortArgument.normalize(args));
    }
}
