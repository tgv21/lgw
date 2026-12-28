package com.lgw.backend.lobby;

import com.lgw.backend.lobby.LobbyExceptions.LobbyConflictException;
import com.lgw.backend.lobby.LobbyExceptions.LobbyNotFoundException;
import com.lgw.backend.lobby.LobbyExceptions.NotHostException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns lobby errors into {@code application/problem+json} responses. The errors of the game start (rejected
 * by the core, core unavailable) are handled by {@link com.lgw.backend.game.GameExceptionHandler}.
 */
@RestControllerAdvice(assignableTypes = {LobbyController.class, RematchController.class})
public class LobbyExceptionHandler {

    @ExceptionHandler
    ProblemDetail notFound(LobbyNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Lobby not found", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail notHost(NotHostException e) {
        return problem(HttpStatus.FORBIDDEN, "Not the host", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail conflict(LobbyConflictException e) {
        return problem(HttpStatus.CONFLICT, "Lobby conflict", e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
