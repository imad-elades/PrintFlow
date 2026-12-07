package com.printflow.iotquality.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.printflow.iotquality.domain.*;
import com.printflow.iotquality.repository.*;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Parses and persists machine telemetry (MQTT topic printflow/machines/{machineCode}/telemetry).
 * RG10: every record is timestamped and attached to a known machine; unknown machines are dropped and logged.
 */
@Service
public class TelemetryIngestService {
    private static final Logger log = LoggerFactory.getLogger(TelemetryIngestService.class);

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Payload(String machineCode, Instant timestamp, MachineStatus status, Double temperature, Long counter, Double speed, Double cycleTimeSeconds, java.util.Map<String, Object> metrics) {
        public Payload(String machineCode, Instant timestamp, MachineStatus status, Double temperature, Long counter, Double speed, Double cycleTimeSeconds) {
            this(machineCode, timestamp, status, temperature, counter, speed, cycleTimeSeconds, null);
        }
    }

    @org.springframework.beans.factory.annotation.Value("${printflow.iot.max-temperature:85}")
    private double maxTemperature;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.core.env.Environment env;

    /** Safe maximum temperature by machine type (same model as the digital twin: nominal x 1.25). Override with printflow.iot.max-temperature.<TYPE> (e.g. printflow.iot.max-temperature.DRYER=210). Unknown types use printflow.iot.max-temperature. */
    double maxTemperatureFor(String type) {
        String t = type == null ? "" : type.toUpperCase();
        Double nominal = switch (t) { case "DTF" -> 55.0; case "DRYER" -> 160.0; case "PRESS" -> 170.0; default -> null; };
        double dflt = nominal == null ? maxTemperature : nominal * 1.25;
        return env == null ? dflt : env.getProperty("printflow.iot.max-temperature." + t, Double.class, dflt);
    }

    private final ObjectMapper mapper;
    private final MachineRepository machines;
    private final TelemetryRepository telemetry;
    private final MachineEventRepository events;

    public TelemetryIngestService(ObjectMapper mapper, MachineRepository machines, TelemetryRepository telemetry, MachineEventRepository events) {
        this.mapper = mapper; this.machines = machines; this.telemetry = telemetry; this.events = events;
    }

    static String codeFromTopic(String topic) {
        String[] p = topic.split("/");
        return p.length >= 4 && p[0].equals("printflow") && p[1].equals("machines") ? p[2] : null;
    }

    /** Returns true when the message was stored. Never throws: a bad message must not kill the MQTT consumer. */
    public boolean ingest(String topic, String payload) {
        try {
            Payload p = mapper.readValue(payload, Payload.class);
            String code = codeFromTopic(topic) != null ? codeFromTopic(topic) : p.machineCode();
            if (code == null || p.status() == null) { log.warn("Telemetry rejected (missing machine or status) on {}", topic); return false; }
            return store(code, p);
        } catch (Exception e) {
            log.warn("Telemetry rejected on {}: {}", topic, e.getMessage());
            return false;
        }
    }

    @Transactional
    public boolean store(String code, Payload p) {
        Optional<Machine> om = machines.findByCode(code);
        if (om.isEmpty()) { log.warn("Telemetry for unknown machine {} ignored (RG10)", code); return false; }
        Machine m = om.get();
        Instant at = p.timestamp() != null ? p.timestamp() : Instant.now();
        Telemetry t = new Telemetry();
        t.setMachineId(m.getId()); t.setRecordedAt(at); t.setStatus(p.status()); t.setTemperature(p.temperature());
        t.setCounter(p.counter()); t.setSpeed(p.speed()); t.setCycleTimeSeconds(p.cycleTimeSeconds());
        t.setMetrics(metricsJson(p.metrics()));
        telemetry.save(t);
        if (m.getStatus() != p.status()) {
            event(m, at, EventType.STATUS_CHANGE, p.status() == MachineStatus.ERROR ? EventSeverity.CRITICAL : EventSeverity.INFO,
                "Status " + m.getStatus() + " -> " + p.status());
            if (p.status() == MachineStatus.ERROR) event(m, at, EventType.ALARM, EventSeverity.CRITICAL, "Machine " + code + " in ERROR");
            m.setStatus(p.status());
        }
        boolean wasOffline = events.findFirstByMachineIdAndTypeOrderByOccurredAtDesc(m.getId(), EventType.OFFLINE)
            .map(o -> m.getLastSeenAt() == null || !o.getOccurredAt().isBefore(m.getLastSeenAt())).orElse(false);
        if (wasOffline) event(m, at, EventType.BACK_ONLINE, EventSeverity.INFO, "Machine " + code + " is back online");
        if (p.temperature() != null && p.temperature() > maxTemperatureFor(m.getType())) {
            boolean recent = events.findFirstByMachineIdAndTypeOrderByOccurredAtDesc(m.getId(), EventType.OVERHEAT)
                .map(o -> o.getOccurredAt().isAfter(Instant.now().minusSeconds(300))).orElse(false);
            if (!recent) event(m, at, EventType.OVERHEAT, EventSeverity.CRITICAL, "Temperature " + p.temperature() + " above threshold " + maxTemperatureFor(m.getType()));
        }
        m.setLastSeenAt(at);
        machines.save(m);
        return true;
    }

    /** Keeps only finite numeric channels with short names (at most 24), stored as JSON; null when there are none. */
    String metricsJson(java.util.Map<String, Object> in) {
        if (in == null || in.isEmpty()) return null;
        java.util.Map<String, Double> clean = new java.util.TreeMap<>();
        for (var e : in.entrySet()) {
            if (e.getKey() != null && e.getKey().matches("[A-Za-z][A-Za-z0-9_]{0,31}") && e.getValue() instanceof Number n && Double.isFinite(n.doubleValue()) && clean.size() < 24) clean.put(e.getKey(), n.doubleValue());
        }
        try { return clean.isEmpty() ? null : mapper.writeValueAsString(clean); } catch (Exception ex) { return null; }
    }

    private void event(Machine m, Instant at, EventType type, EventSeverity sev, String msg) {
        MachineEvent e = new MachineEvent();
        e.setMachineId(m.getId()); e.setOccurredAt(at); e.setType(type); e.setSeverity(sev); e.setMessage(msg);
        events.save(e);
    }
}
