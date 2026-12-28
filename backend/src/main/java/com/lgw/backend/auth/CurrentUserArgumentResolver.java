package com.lgw.backend.auth;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Resolves {@link CurrentUser @CurrentUser} {@link DiscordUser} parameters.
 *
 * <ul>
 *   <li>Logged in with Discord: the Discord account.</li>
 *   <li>Dev login ({@code lgw.dev-login=true}, set by the {@code dev} profile only): the user named by the
 *       {@value #DEV_USER_HEADER} header (id: letters, digits, {@code -}, {@code _}, at most 32), with the
 *       display name of the {@value #DEV_NAME_HEADER} header (URL-encoded, optional). Lets several players
 *       be tried locally without Discord: one browser tab per player.</li>
 * </ul>
 */
public class CurrentUserArgumentResolver implements HandlerMethodArgumentResolver {

    public static final String DEV_USER_HEADER = "X-Lgw-Dev-User";
    public static final String DEV_NAME_HEADER = "X-Lgw-Dev-Name";

    private static final Pattern DEV_ID = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private static final int MAX_NAME_LENGTH = 32;

    private final boolean devLogin;

    public CurrentUserArgumentResolver(boolean devLogin) {
        this.devLogin = devLogin;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentUser.class)
                && DiscordUser.class.equals(parameter.getParameterType());
    }

    @Override
    public DiscordUser resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                       NativeWebRequest request, WebDataBinderFactory binderFactory) {
        DiscordUser user = resolve(request);
        CurrentUser annotation = parameter.getParameterAnnotation(CurrentUser.class);
        if (user == null && annotation != null && annotation.required()) {
            throw new NotLoggedInException();
        }
        return user;
    }

    private DiscordUser resolve(NativeWebRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof OAuth2User principal) {
            return DiscordUser.from(principal);
        }
        if (!devLogin) {
            return null;
        }
        String id = request.getHeader(DEV_USER_HEADER);
        if (id == null || !DEV_ID.matcher(id).matches()) {
            return null;
        }
        String name = devName(request.getHeader(DEV_NAME_HEADER));
        return new DiscordUser(id, id, name == null ? id : name, null, null);
    }

    private static String devName(String header) {
        if (header == null) {
            return null;
        }
        try {
            String name = URLDecoder.decode(header, StandardCharsets.UTF_8).strip();
            if (name.isEmpty()) {
                return null;
            }
            return name.length() > MAX_NAME_LENGTH ? name.substring(0, MAX_NAME_LENGTH) : name;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
