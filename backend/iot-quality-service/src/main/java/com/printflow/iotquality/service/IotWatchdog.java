package com.printflow.iotquality.service;

import com.printflow.iotquality.domain.*;
import com.printflow.iotquality.repository.*;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Background jobs: offline detection (no telemetry for N seconds -> one OFFLINE event per silence period)
 * and retention purge (telemetry / events older than N days are deleted).
 */
@Component
public class IotWatchdog {
    private static final Logger log = LoggerFactory.getLogger(IotWatchdog.class);
    private final MachineRepository machines;
    private final MachineEventRepository events;
    private final TelemetryRepository telemetry;
    private final TransactionTemplate tx;
    private final Counter offlineCounter, purgedCounter;
    @Value("${printflow.iot.offline-after-seconds:120}") private long offlineAfter;
    @Value("${printflow.iot.retention-days:30}") private long retentionDays;

    public IotWatchdog(MachineRepository machines, MachineEventRepository events, TelemetryRepository telemetry,
                       TransactionTemplate tx, MeterRegistry meters) {
        this.machines = machines; this.events = events; this.telemetry = telemetry; this.tx = tx;
        this.offlineCounter = meters.counter("printflow.iot.offline.detected");
        this.purgedCounter = meters.counter("printflow.iot.retention.purged");
    }

    @Scheduled(fixedDelayString = "${printflow.iot.watchdog-interval-ms:30000}", initialDelay = 20000)
    public int detectOffline() {
        try { return detectOffline(Instant.now()); }
        catch (Exception e) { log.warn("Offline watchdog failed (will retry): {}", e.getMessage()); return 0; }
    }

    public int detectOffline(Instant now) {
        Instant limit = now.minus(Duration.ofSeconds(offlineAfter));
        int n = 0;
        for (Machine m : machines.findAll()) {
            if (m.getLastSeenAt() == null || m.getLastSeenAt().isAfter(limit)) continue;
            boolean already = events.findFirstByMachineIdAndTypeOrderByOccurredAtDesc(m.getId(), EventType.OFFLINE)
                .map(e -> !e.getOccurredAt().isBefore(m.getLastSeenAt())).orElse(false);
            if (already) continue;
            MachineEvent e = new MachineEvent();
            e.setMachineId(m.getId()); e.setOccurredAt(now); e.setType(EventType.OFFLINE); e.setSeverity(EventSeverity.WARNING);
            e.setMessage("No telemetry from " + m.getCode() + " since " + m.getLastSeenAt());
            events.save(e); n++; offlineCounter.increment();
        }
        return n;
    }

    @Scheduled(cron = "${printflow.iot.retention-cron:0 15 3 * * *}")
    public void purge() {
        try { purge(Instant.now()); } catch (Exception e) { log.warn("Retention purge failed: {}", e.getMessage()); }
    }

    public long purge(Instant now) {
        Instant cutoff = now.minus(Duration.ofDays(retentionDays));
        Long removed = tx.execute(s -> telemetry.deleteByRecordedAtBefore(cutoff) + events.deleteByOccurredAtBefore(cutoff));
        long r = removed == null ? 0 : removed;
        purgedCounter.increment(r);
        log.info("Retention purge removed {} rows older than {}", r, cutoff);
        return r;
    }
}
