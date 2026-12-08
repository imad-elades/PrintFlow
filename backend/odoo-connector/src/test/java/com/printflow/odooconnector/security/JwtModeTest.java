package com.printflow.odooconnector.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ODOO_CONNECTOR_API_AUTH=jwt: the connector's pages need a PrintFlow token with the right realm role. */
@SpringBootTest(properties = {"ODOO_CONNECTOR_API_AUTH=jwt", "ODOO_CONNECTOR_PASSWORD=x", "ODOO_BOT_PASSWORD=x"})
@AutoConfigureMockMvc
@AutoConfigureObservability
class JwtModeTest {

    @Autowired MockMvc http;

    private static org.springframework.test.web.servlet.request.RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority(role));
    }

    @Test
    void statusAndInvoicesNeedAManagerOrAnAdmin() throws Exception {
        http.perform(get("/status")).andExpect(status().isUnauthorized());
        http.perform(get("/invoices")).andExpect(status().isUnauthorized());
        http.perform(get("/status").with(as("ROLE_SALES"))).andExpect(status().isForbidden());
        http.perform(get("/status").with(as("ROLE_SERVICE"))).andExpect(status().isForbidden());
        http.perform(get("/status").with(as("ROLE_MANAGER"))).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        http.perform(get("/invoices").with(as("ROLE_ADMIN"))).andExpect(status().isOk());
    }

    @Test
    void metricsAreForTheScraperAndTheManagers() throws Exception {
        http.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        http.perform(get("/actuator/prometheus").with(as("ROLE_OPERATOR"))).andExpect(status().isForbidden());
        http.perform(get("/actuator/prometheus").with(as("ROLE_SERVICE"))).andExpect(status().isOk());
    }

    @Test
    void probesStayOpenAndDetailsNeedARole() throws Exception {
        http.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        http.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.sync.status").value("UP"))
                .andExpect(jsonPath("$.components.sync.details").doesNotExist());
        http.perform(get("/actuator/health").with(as("ROLE_MANAGER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.sync.details.invoices").value("OFF: flow disabled"));
    }

    @Test
    void everythingElseIsRefused() throws Exception {
        http.perform(get("/actuator/env").with(as("ROLE_ADMIN"))).andExpect(status().isForbidden());
        http.perform(post("/status").with(as("ROLE_ADMIN"))).andExpect(status().isForbidden());
        http.perform(get("/nothing-here")).andExpect(status().isUnauthorized());
    }

    @Test
    void keycloakRealmRolesBecomeAuthorities() {
        var token = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("t").header("alg", "none")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60))
                .claim("realm_access", Map.of("roles", List.of("ROLE_MANAGER", "SERVICE"))).build();

        assertThat(SecurityConfig.realmRoles(token)).extracting(Object::toString).containsExactlyInAnyOrder("ROLE_MANAGER", "ROLE_SERVICE");
        var noRoles = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("t").header("alg", "none")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).claim("sub", "x").build();
        assertThat(SecurityConfig.realmRoles(noRoles)).isEmpty();
    }
}
