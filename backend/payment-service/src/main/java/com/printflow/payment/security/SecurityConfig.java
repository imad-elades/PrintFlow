package com.printflow.payment.security;

import java.util.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Every microservice is an OAuth2 Resource Server: it validates the JWT itself (signature, issuer, expiry,
 * audience) and maps Keycloak realm roles (realm_access.roles) to Spring authorities.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(c -> c.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/actuator/health/**", "/actuator/info", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                .requestMatchers("/api/payments/webhook", "/api/payments/webhook/**").permitAll()
                .requestMatchers("/api/payments/callback", "/api/payments/callback/**").permitAll()   // hosted-page callbacks: authenticated by HMAC hash inside payment-service
                .requestMatchers("/error").permitAll()  // lets the error controller render real status/body (else anyRequest denyAll turns every API error into 401/403 empty)
                .requestMatchers("/api/**").authenticated()
                .anyRequest().denyAll())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter c = new JwtAuthenticationConverter();
        c.setJwtGrantedAuthoritiesConverter(KeycloakRoles::extract);
        c.setPrincipalClaimName("preferred_username");
        return c;
    }

    /** Reads realm_access.roles; roles are already named ROLE_* in the PRINTFLOW realm (prefix added if missing). */
    static final class KeycloakRoles {
        @SuppressWarnings("unchecked")
        static Collection<GrantedAuthority> extract(Jwt jwt) {
            Object ra = jwt.getClaims().get("realm_access");
            List<GrantedAuthority> out = new ArrayList<>();
            if (ra instanceof Map<?, ?> m && m.get("roles") instanceof Collection<?> roles) {
                for (Object r : roles) {
                    String s = String.valueOf(r);
                    out.add(new SimpleGrantedAuthority(s.startsWith("ROLE_") ? s : "ROLE_" + s));
                }
            }
            return out;
        }
    }
}
