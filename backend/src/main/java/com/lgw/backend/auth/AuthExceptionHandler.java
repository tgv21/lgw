package com.lgw.backend.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Turns {@link NotLoggedInException} into a 401 {@code application/problem+json} response. */
@RestControllerAdvice
public class AuthExceptionHandler {

    @ExceptionHandler
    ProblemDetail notLoggedIn(NotLoggedInException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage());
        problem.setTitle("Not logged in");
        return problem;
    }
}
