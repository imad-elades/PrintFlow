package com.printflow.communication.security;

import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

public final class CurrentUser {
    private CurrentUser() {}

    public static String username() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a instanceof JwtAuthenticationToken t) {
            Object u = t.getToken().getClaims().get("preferred_username");
            return u != null ? u.toString() : t.getName();
        }
        return a != null ? a.getName() : "system";
    }

    public static String email() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a instanceof JwtAuthenticationToken t) {
            Object u = t.getToken().getClaims().get("email");
            return u != null ? u.toString() : null;
        }
        return null;
    }

    public static Set<String> roles() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null) return Set.of();
        return a.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }

    public static boolean hasAnyRole(String... roles) {
        Set<String> mine = roles();
        for (String r : roles) if (mine.contains("ROLE_" + r)) return true;
        return false;
    }

    public static String token() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a instanceof JwtAuthenticationToken t ? t.getToken().getTokenValue() : null;
    }
}
