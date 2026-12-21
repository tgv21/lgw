package com.lgw.backend.game;

import com.lgw.backend.core.CoreUnavailableException;
import com.lgw.backend.game.GameExceptions.EventRejectedException;
import com.lgw.backend.game.GameExceptions.GameNotFoundException;
import com.lgw.backend.game.GameExceptions.GameRejectedException;
import com.lgw.backend.game.GameExceptions.NotAllowedException;
import com.lgw.backend.lobby.LobbyController;
import com.lgw.backend.map.MapController;
import com.lgw.backend.map.MapNotFoundException;
import com.lgw.backend.role.RoleController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Turns game, map, role and lobby errors (shared ones) into {@code application/problem+json} responses. */
@RestControllerAdvice(assignableTypes = {GameController.class, MapController.class, LobbyController.class,
        RoleController.class})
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
