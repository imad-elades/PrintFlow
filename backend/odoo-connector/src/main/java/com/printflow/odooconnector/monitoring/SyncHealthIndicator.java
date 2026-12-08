package com.printflow.odooconnector.monitoring;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * "sync" in /actuator/health: DOWN as soon as one flow is DOWN (alert threshold reached, or scheduler stuck).
 * It is not part of the liveness probe (/actuator/health/liveness): Odoo being down is no reason to restart the
 * connector, which retries by itself.
 */
@Component
public class SyncHealthIndicator implements HealthIndicator {

    private final SyncMonitor monitor;

    public SyncHealthIndicator(SyncMonitor monitor) { this.monitor = monitor; }

    @Override
    public Health health() {
        var flows = monitor.flows();
        boolean down = flows.values().stream().anyMatch(SyncMonitor.FlowHealth::down);
        Health.Builder h = down ? Health.down() : Health.up();
        flows.forEach((name, f) -> h.withDetail(name, f.reason() == null ? f.status() : f.status() + ": " + f.reason()));
        return h.build();
    }
}
