package com.printflow.assistant.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class KeycloakRolesTest {
    @Test void mapsRealmAccessRolesToAuthorities() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60))
            .claim("realm_access", Map.of("roles", List.of("ROLE_SALES", "OPERATOR"))).build();
        assertThat(SecurityConfig.KeycloakRoles.extract(jwt).stream().map(GrantedAuthority::getAuthority))
            .containsExactlyInAnyOrder("ROLE_SALES", "ROLE_OPERATOR");
    }

    @Test void noRealmAccessMeansNoAuthorities() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).claim("sub", "x").build();
        assertThat(SecurityConfig.KeycloakRoles.extract(jwt)).isEmpty();
    }
}
