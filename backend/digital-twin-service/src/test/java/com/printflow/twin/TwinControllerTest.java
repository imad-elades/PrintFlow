package com.printflow.twin;

import static org.junit.jupiter.api.Assertions.*;

import com.printflow.twin.security.BearerRelayClient;
import com.printflow.twin.web.TwinController;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class TwinControllerTest {
    @Test void stateCoalescesConcurrentRequestsAndCachesShortTtl() throws Exception {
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
        TwinController ctrl = new TwinController(stub, "http://iot", "http://prod", 2000L);
        Map<String, Object> first = ctrl.state();
        Map<String, Object> second = ctrl.state();

        assertEquals(3, calls.get(), "only 1 batch of 3 parallel downstream calls within 2s TTL");
        assertSame(first, second);
        @SuppressWarnings("unchecked")
        Map<String, Object> kpi = (Map<String, Object>) first.get("kpi");
        assertEquals(1, kpi.get("machines"));
        assertEquals(60L, kpi.get("backlogUnits"));
    }
}
