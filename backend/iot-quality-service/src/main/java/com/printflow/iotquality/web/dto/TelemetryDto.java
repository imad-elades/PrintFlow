package com.printflow.iotquality.web.dto;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import com.printflow.iotquality.domain.*;

/** metrics: optional extra channels of the machine (ink levels, pressure, power, counters...), e.g. {"inkC":82.5,"powerKw":1.4}. */
public record TelemetryDto(UUID id, UUID machineId, Instant recordedAt, MachineStatus status, Double temperature, Long counter, Double speed, Double cycleTimeSeconds, Map<String, Double> metrics, Instant createdAt, Instant updatedAt) {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    public static TelemetryDto from(Telemetry e) {
        return new TelemetryDto(e.getId(), e.getMachineId(), e.getRecordedAt(), e.getStatus(), e.getTemperature(), e.getCounter(), e.getSpeed(), e.getCycleTimeSeconds(), parse(e.getMetrics()), e.getCreatedAt(), e.getUpdatedAt());
    }
    static Map<String, Double> parse(String json) {
        if (json == null || json.isBlank()) return null;
        try { return MAPPER.readValue(json, new TypeReference<Map<String, Double>>() {}); } catch (Exception ex) { return null; }
    }
}
