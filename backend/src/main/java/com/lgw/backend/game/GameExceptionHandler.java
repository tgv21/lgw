package com.lgw.backend.game;

import com.lgw.backend.core.CoreUnavailableException;
import com.lgw.backend.game.GameExceptions.EventRejectedException;
import com.lgw.backend.game.GameExceptions.GameNotFoundException;
import com.lgw.backend.game.GameExceptions.GameRejectedException;
import com.lgw.backend.game.GameExceptions.InvalidSettingException;
import com.lgw.backend.game.GameExceptions.NotAllowedException;
import com.lgw.backend.lobby.LobbyController;
import com.lgw.backend.lobby.RematchController;
import com.lgw.backend.map.MapController;
import com.lgw.backend.map.MapNotFoundException;
import com.lgw.backend.role.RoleController;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns game, map, role and lobby errors (shared ones) into {@code application/problem+json} responses. Comes before
 * the handler of Spring Boot, so an invalid request body says which field is wrong.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {GameController.class, MapController.class, LobbyController.class,
        RematchController.class, RoleController.class})
public class GameExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GameExceptionHandler.class);

    @ExceptionHandler
    ProblemDetail notFound(GameNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Game not found", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail mapNotFound(MapNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Map not found", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail gameRejected(GameRejectedException e) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, "Game configuration rejected by the core", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail notAllowed(NotAllowedException e) {
        return problem(HttpStatus.FORBIDDEN, "Not allowed", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail eventRejected(EventRejectedException e) {
        return problem(HttpStatus.CONFLICT, "Event rejected", e.getMessage());
    }

    /**
     * A request body breaking a rule ({@code @Valid}): says which field and why, e.g. {@code phaseDurationSeconds must
     * be at least 60 seconds}, instead of Spring's "Invalid request content". The fields are listed in
     * {@code fields} (field name → message), for the frontend.
     */
    @ExceptionHandler
    ProblemDetail invalidRequest(MethodArgumentNotValidException e) {
        Map<String, String> fields = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors()
                .forEach(error -> fields.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return invalidFields(fields);
    }

    /** A setting out of the bounds given by another one: same answer as an invalid field of the body. */
    @ExceptionHandler
    ProblemDetail invalidSetting(InvalidSettingException e) {
        return invalidFields(Map.of(e.field(), e.problem()));
    }

    private static ProblemDetail invalidFields(Map<String, String> fields) {
        String detail = fields.isEmpty()
                ? "invalid request"
                : fields.entrySet().stream()
                        .map(field -> field.getKey() + " " + field.getValue())
                        .collect(Collectors.joining("; "));
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "Invalid request", detail);
        problem.setProperty("fields", fields);
        return problem;
    }

    @ExceptionHandler
    ProblemDetail coreUnavailable(CoreUnavailableException e) {
        log.warn("Core unavailable: {}", e.getMessage());
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Core unavailable", e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
