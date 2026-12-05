package com.printflow.gateway;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

/**
 * The gateway is the protected entry point (token required on /api/**) but not the only security boundary:
 * every microservice validates the JWT and the roles again. No business logic here.
 * The Angular app is served from the same origin (static resources), so the browser needs no CORS for it.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    SecurityWebFilterChain chain(ServerHttpSecurity http) {
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
            .cors(c -> {})
            .authorizeExchange(a -> a
                .pathMatchers("/actuator/health/**", "/actuator/info", "/fallback/**").permitAll()
                // Payment provider webhooks/callbacks are anonymous by design: each one authenticates with its own signature (HMAC).
                .pathMatchers(org.springframework.http.HttpMethod.POST, "/api/public/register").permitAll()
                .pathMatchers("/api/payments/webhook", "/api/payments/webhook/**", "/api/payments/callback", "/api/payments/callback/**").permitAll()
                // metrics/prometheus/env are exposed by the actuator: never anonymous (was open through anyExchange().permitAll()).
                .pathMatchers("/actuator/**").hasAuthority("ROLE_ADMIN")
                .pathMatchers("/api/**").authenticated()
                .anyExchange().permitAll())              // static Angular app, /docs/** OpenAPI contracts
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(new ReactiveJwtAuthenticationConverterAdapter(converter()))))
            .build();
    }

    static JwtAuthenticationConverter converter() {
        JwtAuthenticationConverter c = new JwtAuthenticationConverter();
        c.setJwtGrantedAuthoritiesConverter(SecurityConfig::roles);
        c.setPrincipalClaimName("preferred_username");
        return c;
    }

    static Collection<GrantedAuthority> roles(Jwt jwt) {
        List<GrantedAuthority> out = new ArrayList<>();
        if (jwt.getClaims().get("realm_access") instanceof Map<?, ?> m && m.get("roles") instanceof Collection<?> rs)
            for (Object r : rs) { String s = String.valueOf(r); out.add(new SimpleGrantedAuthority(s.startsWith("ROLE_") ? s : "ROLE_" + s)); }
        return out;
    }

    @Bean
    CorsConfigurationSource cors(@Value("${printflow.cors.allowed-origins}") List<String> origins) {
        CorsConfiguration c = new CorsConfiguration();
        c.setAllowedOrigins(origins);
        c.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        c.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "X-Correlation-Id", "Idempotency-Key"));
        c.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource s = new UrlBasedCorsConfigurationSource();
        s.registerCorsConfiguration("/api/**", c);
        return s;
    }
}
