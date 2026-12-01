package com.printflow.payment.security;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** Claims of the currently authenticated user (JWT principal). */
public final class CurrentUser {
    private CurrentUser() {}

    private static Jwt jwt() {
        var a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getPrincipal() instanceof Jwt j ? j : null;
    }

    public static String username() {
        Jwt j = jwt();
        return j == null ? "system" : j.getClaimAsString("preferred_username");
    }

    public static String email() {
        Jwt j = jwt();
        return j == null ? null : j.getClaimAsString("email");
    }

    public static String subject() {
        Jwt j = jwt();
        return j == null ? null : j.getSubject();
    }

    public static String tokenValue() {
        Jwt j = jwt();
        return j == null ? null : j.getTokenValue();
    }
}
