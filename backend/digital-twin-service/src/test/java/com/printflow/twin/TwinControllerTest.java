package com.printflow.twin;

import static org.junit.jupiter.api.Assertions.*;

import com.printflow.twin.security.BearerRelayClient;
import com.printflow.twin.web.TwinController;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class TwinControllerTest {
    @AfterEach void clearCtx() { SecurityContextHolder.clearContext(); }

    private static JwtAuthenticationToken jwtAuth(String role, String tokenValue) {
        Jwt jwt = Jwt.withTokenValue(tokenValue).header("alg", "none").claim("preferred_username", role.toLowerCase()).build();
        return new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority(role)));
    }

    @Test void stateCoalescesConcurrentRequestsAndCachesShortTtl() {
        AtomicInteger calls = new AtomicInteger();
        BearerRelayClient stub = new BearerRelayClient() {
            @Override
            public Map<String, Object> get(String baseUrl, String path, String token) {
                calls.incrementAndGet();
                if (path.startsWith("/api/machines")) {
                    return Map.of("content", List.of(Map.of("id", "m1", "code", "M-DTF-01", "name", "DTF 1", "type", "DTF", "status", "RUNNING")));
                }
                if (path.startsWith("/api/telemetry")) {
                    return Map.of("content", List.of(Map.of("machineId", "m1", "recordedAt", Instant.now().toString(), "status", "RUNNING", "temperature", 55.0, "cycleTimeSeconds", 36.0)));
                }
                return Map.of("content", List.of(Map.of("status", "IN_PROGRESS", "plannedQuantity", 100, "goodQuantity", 40)));
            }
        };
        SecurityContextHolder.getContext().setAuthentication(jwtAuth("ROLE_ADMIN", "tok-admin"));

        TwinController ctrl = new TwinController(stub, "http://iot", "http://prod", 2000L);
        Map<String, Object> first = ctrl.state();
        Map<String, Object> second = ctrl.state();

        assertEquals(3, calls.get(), "only 1 batch of 3 parallel downstream calls within 2s TTL for same role");
        assertSame(first, second);
        @SuppressWarnings("unchecked")
        Map<String, Object> kpi = (Map<String, Object>) first.get("kpi");
        assertEquals(1, kpi.get("machines"));
        assertEquals(60L, kpi.get("backlogUnits"));
    }

    @Test void stateCacheDoesNotLeakBroadRoleDataToRestrictedRoleWithinTtl() {
        AtomicInteger calls = new AtomicInteger();
        BearerRelayClient stub = new BearerRelayClient() {
            @Override
            public Map<String, Object> get(String baseUrl, String path, String token) {
                calls.incrementAndGet();
                if (path.startsWith("/api/machines")) {
                    return Map.of("content", List.of(Map.of("id", "m1", "code", "M-DTF-01", "name", "DTF 1", "type", "DTF", "status", "RUNNING")));
                }
                if (path.startsWith("/api/telemetry")) {
                    return Map.of("content", List.of(Map.of("machineId", "m1", "recordedAt", Instant.now().toString(), "status", "RUNNING", "temperature", 55.0, "cycleTimeSeconds", 36.0)));
                }
                if ("tok-maintenance".equals(token)) {
                    throw new TransientRemoteException("Service http://prod : HTTP 403");
                }
                return Map.of("content", List.of(Map.of("status", "IN_PROGRESS", "plannedQuantity", 100, "goodQuantity", 40)));
            }
        };
        TwinController ctrl = new TwinController(stub, "http://iot", "http://prod", 2000L);

        SecurityContextHolder.getContext().setAuthentication(jwtAuth("ROLE_ADMIN", "tok-admin"));
        Map<String, Object> broad = ctrl.state();

        // Immediately within 2s TTL: restricted role MAINTENANCE must not receive ADMIN's backlogUnits
        SecurityContextHolder.getContext().setAuthentication(jwtAuth("ROLE_MAINTENANCE", "tok-maintenance"));
        Map<String, Object> restricted = ctrl.state();
        Map<String, Object> restrictedCached = ctrl.state();

        assertEquals(6, calls.get(), "broad and restricted roles maintain separate cache entries");
        assertSame(restricted, restrictedCached);
        @SuppressWarnings("unchecked")
        Map<String, Object> kpiBroad = (Map<String, Object>) broad.get("kpi");
        @SuppressWarnings("unchecked")
        Map<String, Object> kpiRestricted = (Map<String, Object>) restricted.get("kpi");
        assertEquals(60L, kpiBroad.get("backlogUnits"));
        assertNull(kpiRestricted.get("backlogUnits"), "restricted role must not see ADMIN cached backlogUnits");
        assertNull(kpiRestricted.get("hoursToClearBacklog"));
    }
}
