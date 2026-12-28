package com.lgw.backend.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Injects the logged-in user as a {@link DiscordUser} controller parameter, see
 * {@link CurrentUserArgumentResolver}.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentUser {

    /** {@code true}: answers 401 when nobody is logged in; {@code false}: the parameter is {@code null}. */
    boolean required() default true;
}
