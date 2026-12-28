package com.lgw.backend.auth;

/** The endpoint needs a logged-in user. → 401 */
public class NotLoggedInException extends RuntimeException {

    public NotLoggedInException() {
        super("You must be logged in");
    }
}
