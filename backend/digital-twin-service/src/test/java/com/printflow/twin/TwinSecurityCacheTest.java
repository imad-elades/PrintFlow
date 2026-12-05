package com.printflow.twin;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.printflow.twin.security.BearerRelayClient;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest(properties = {
    "printflow.services.iot-url=http://localhost:1",
    "printflow.services.production-url=http://localhost:1",
    "spring.security.oauth2.resourceserver.jwt.issuer-uri=",
    "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:1/unused"
})
@AutoConfigureMockMvc
class TwinSecurityCacheTest {
    @Autowired MockMvc mvc;
    @MockBean BearerRelayClient relay;

    static RequestPostProcessor as(String role, String tok) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role))
            .jwt(j -> j.claim("preferred_username", role.toLowerCase()).tokenValue(tok));
    }

    @Test void broadThenRestrictedWithinTtlAndCustomerForbidden() throws Exception {
        when(relay.get(anyString(), anyString(), anyString())).thenAnswer(inv -> {
            String path = inv.getArgument(1);
            String tok = inv.getArgument(2);
            if (path.startsWith("/api/machines")) {
                return Map.of("content", List.of(Map.of("id", "m1", "code", "M-DTF-01", "name", "DTF 1", "type", "DTF", "status", "RUNNING")));
            }
            if (path.startsWith("/api/telemetry")) {
                return Map.of("content", List.of(Map.of("machineId", "m1", "recordedAt", Instant.now().toString(), "status", "RUNNING", "temperature", 55.0, "cycleTimeSeconds", 36.0)));
            }
            if ("tok-maint".equals(tok)) {
                throw new BearerRelayClient.TransientRemoteException("403");
            }
            return Map.of("content", List.of(Map.of("status", "IN_PROGRESS", "plannedQuantity", 100, "goodQuantity", 40)));
        });

        mvc.perform(get("/api/twin/state").with(as("ADMIN", "tok-admin")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.kpi.backlogUnits").value(60));

        mvc.perform(get("/api/twin/state").with(as("MAINTENANCE", "tok-maint")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.kpi.backlogUnits").value(org.hamcrest.Matchers.nullValue()));

        mvc.perform(get("/api/twin/state").with(as("CUSTOMER", "tok-cust")))
            .andExpect(status().isForbidden());
    }
}
