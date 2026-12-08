package com.printflow.odooconnector.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Access to the connector's pages. Same model as the PrintFlow services (OAuth2 resource server, Keycloak realm roles
 * from realm_access.roles), written here so that no team file changes.
 * <table>
 *   <tr><th>Path</th><th>none (default)</th><th>jwt</th></tr>
 *   <tr><td>/actuator/health/**, /actuator/info</td><td>open</td><td>open (probes)</td></tr>
 *   <tr><td>GET /status, GET /invoices</td><td>open</td><td>ROLE_ADMIN, ROLE_MANAGER</td></tr>
 *   <tr><td>/actuator/prometheus</td><td>open</td><td>ROLE_ADMIN, ROLE_MANAGER, ROLE_SERVICE (the scraper)</td></tr>
 *   <tr><td>anything else</td><td>open (nothing there)</td><td>refused</td></tr>
 * </table>
 * The connector only ever answers GET: there is nothing to forge (CSRF off, stateless).
 */
@Configuration
public class SecurityConfig {
    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, ApiProperties api) throws Exception {
        http.csrf(c -> c.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .httpBasic(b -> b.disable())
            .formLogin(f -> f.disable());
        if (api.auth() == ApiProperties.Mode.NONE) {
            log.info("Connector pages without login (ODOO_CONNECTOR_API_AUTH=none): keep the port on 127.0.0.1");
            http.authorizeHttpRequests(a -> a.anyRequest().permitAll());
            return http.build();
        }
        log.info("Connector pages need a PrintFlow token (ODOO_CONNECTOR_API_AUTH=jwt)");
        http.authorizeHttpRequests(a -> a
                .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                .requestMatchers(HttpMethod.GET, "/status", "/invoices").hasAnyRole("ADMIN", "MANAGER")
                .requestMatchers(HttpMethod.GET, "/actuator/prometheus").hasAnyRole("ADMIN", "MANAGER", "SERVICE")
                .anyRequest().denyAll())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter c = new JwtAuthenticationConverter();
        c.setJwtGrantedAuthoritiesConverter(SecurityConfig::realmRoles);
        c.setPrincipalClaimName("preferred_username");
        return c;
    }

    /** Keycloak realm_access.roles, already named ROLE_* in the PRINTFLOW realm (prefix added if missing). */
    static Collection<GrantedAuthority> realmRoles(Jwt jwt) {
        List<GrantedAuthority> out = new ArrayList<>();
        if (jwt.getClaims().get("realm_access") instanceof Map<?, ?> m && m.get("roles") instanceof Collection<?> roles) {
            for (Object r : roles) {
                String s = String.valueOf(r);
                out.add(new SimpleGrantedAuthority(s.startsWith("ROLE_") ? s : "ROLE_" + s));
            }
        }
        return out;
    }
}
