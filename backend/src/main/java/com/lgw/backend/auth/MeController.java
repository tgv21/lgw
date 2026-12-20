package com.lgw.backend.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class MeController {

    /**
     * How the frontend can log in.
     *
     * @param discord  Discord login available ({@code GET /oauth2/authorization/discord})
     * @param devLogin dev login available: any id in the {@code X-Lgw-Dev-User} header ({@code dev} profile)
     */
    public record AuthOptions(boolean discord, boolean devLogin) {
    }

    private final boolean devLogin;

    public MeController(@Value("${lgw.dev-login:false}") boolean devLogin) {
        this.devLogin = devLogin;
    }

    /** Returns the account of the logged-in player; 401 if nobody is logged in. */
    @GetMapping("/me")
    public DiscordUser me(@CurrentUser DiscordUser user) {
        return user;
    }

    /** Public: lets the frontend show the right login buttons. */
    @GetMapping("/auth/options")
    public AuthOptions options() {
        return new AuthOptions(!devLogin, devLogin);
    }
}
