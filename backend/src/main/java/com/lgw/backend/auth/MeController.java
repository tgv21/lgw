package com.lgw.backend.auth;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class MeController {

    /** Returns the Discord account of the logged-in player. */
    @GetMapping("/me")
    public DiscordUser me(@AuthenticationPrincipal OAuth2User principal) {
        return DiscordUser.from(principal);
    }
}
