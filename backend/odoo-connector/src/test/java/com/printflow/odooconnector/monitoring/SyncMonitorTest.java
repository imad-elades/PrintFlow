package com.printflow.odooconnector.monitoring;

import com.printflow.odooconnector.invoicing.InvoiceResult;
import com.printflow.odooconnector.monitoring.SyncMonitor.Flow;
import com.printflow.odooconnector.payment.InvoiceStatus;
import com.printflow.odooconnector.payment.PaymentSnapshot;
import com.printflow.odooconnector.payment.PaymentStatus;
import com.printflow.odooconnector.purchasing.PurchaseReport;
import com.printflow.odooconnector.purchasing.ReplenishmentResult;
import com.printflow.odooconnector.sync.SyncReport;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SyncMonitorTest {

    private static final Instant T0 = Instant.parse("2026-12-08T07:00:00Z");
    private static final AlertProperties ALERT = new AlertProperties("exploitation@printflow.local", 3, null, ZoneOffset.ofHours(1));
    private static final Map<Flow, Duration> BOTH = Map.of(Flow.INVOICES, Duration.ofSeconds(15), Flow.PURCHASING, Duration.ofMinutes(5));

    /** A clock the test moves by hand. */
    static final class TestClock extends Clock {
        Instant now = T0;
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
        void advance(Duration d) { now = now.plus(d); }
    }

    record Mail(String subject, String body) {}

    private final TestClock clock = new TestClock();
    private final List<Mail> mails = new ArrayList<>();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    private SyncMonitor monitor(Map<Flow, Duration> active) {
        return new SyncMonitor(ALERT, (subject, body) -> mails.add(new Mail(subject, body)), registry, clock, active);
    }

    private static SyncReport ok(int created) {
        return new SyncReport(T0, 120, created, created, 0, 0, List.of(), null);
    }

    private static SyncReport down(String error) {
        return new SyncReport(T0, 5, 0, 0, 0, 0, List.of(), error);
    }

    private static SyncReport oneOrderFails() {
        var failed = new InvoiceResult("PF-2026-0003", InvoiceResult.Status.FAILED, null, null, null, null, null, List.of(),
                "Odoo refused account.move.create: product missing");
        return new SyncReport(T0, 80, 2, 0, 1, 1, List.of(failed), null);
    }

    private void runs(SyncMonitor m, SyncReport r, int times) {
        for (int i = 0; i < times; i++) {
            clock.advance(Duration.ofSeconds(15));
            m.invoicesRun(r, null);
        }
    }

    @Test
    void aShortHiccupWarnsNobody() {
        var m = monitor(BOTH);

        runs(m, down("Odoo unreachable"), 2);
        assertThat(m.health(Flow.INVOICES).status()).isEqualTo("FAILING");
        runs(m, ok(0), 1);

        assertThat(mails).isEmpty();
        assertThat(m.health(Flow.INVOICES).status()).isEqualTo("UP");
        assertThat(m.health(Flow.INVOICES).consecutiveFailures()).isZero();
    }

    @Test
    void aRecoveryWithNothingPendingSaysSo() {
        var m = monitor(BOTH);

        runs(m, down("Odoo unreachable"), 3);
        runs(m, ok(0), 1);

        assertThat(mails.get(1).body()).contains("Aucune facture n'était en attente : tout est à jour.");
    }

    @Test
    void oneAlertAtTheThresholdThenSilenceThenOneRecoveryMail() {
        var m = monitor(BOTH);

        runs(m, down("Odoo unreachable: Connection refused"), 6);

        assertThat(mails).hasSize(1);
        Mail alert = mails.get(0);
        assertThat(alert.subject()).contains("ALERTE", "F1/F2");
        assertThat(alert.body()).contains("3 passages de suite", "Connection refused", "08/12/2026 à 08:00:15 (+01:00)",
                "toutes les 15 s", "rétablie");
        assertThat(m.health(Flow.INVOICES).down()).isTrue();
        assertThat(m.health(Flow.INVOICES).failingSince()).isEqualTo(T0.plusSeconds(15));

        runs(m, ok(2), 1);

        assertThat(mails).hasSize(2);
        Mail back = mails.get(1);
        assertThat(back.subject()).contains("RÉTABLI", "F1/F2");
        assertThat(back.body()).contains("6 passages en échec", "1 min 30 s", "2 facture(s) en attente créée(s)", "Connection refused");
        assertThat(m.health(Flow.INVOICES).status()).isEqualTo("UP");
        assertThat(m.health(Flow.INVOICES).lastError()).isNull();
    }

    @Test
    void aFailedOrderIsAFailureAndIsNamedInTheAlert() {
        var m = monitor(BOTH);

        runs(m, oneOrderFails(), 3);

        assertThat(mails).hasSize(1);
        assertThat(mails.get(0).body()).contains("1 order(s) failed: PF-2026-0003: Odoo refused account.move.create");
    }

    @Test
    void warningsAreNotFailures() {
        var m = monitor(BOTH);
        var noVendor = new ReplenishmentResult("FILM-DTF-ROLL", ReplenishmentResult.Status.NO_SUPPLIER, null, null, null, null, null,
                List.of(), "add a vendor in Odoo");

        for (int i = 0; i < 4; i++) m.purchasesRun(PurchaseReport.of(T0, 10, List.of(noVendor)));

        assertThat(m.health(Flow.PURCHASING).status()).isEqualTo("UP");
        assertThat(mails).isEmpty();
    }

    @Test
    void flowsAreSupervisedApart() {
        var m = monitor(BOTH);

        for (int i = 0; i < 3; i++) {
            m.purchasesRun(PurchaseReport.error(T0, 5, "PrintFlow refused GET /api/stock-alerts (HTTP 403)"));
            m.invoicesRun(ok(0), null);
        }

        assertThat(m.health(Flow.PURCHASING).down()).isTrue();
        assertThat(m.health(Flow.INVOICES).status()).isEqualTo("UP");
        assertThat(mails).singleElement().satisfies(mail -> assertThat(mail.subject()).contains("F3"));
        var health = new SyncHealthIndicator(m).health();
        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("invoices", "UP")
                .hasEntrySatisfying("purchasing", d -> assertThat(String.valueOf(d)).startsWith("DOWN: 3 failed runs in a row"));
    }

    @Test
    void aFlowThatStopsRunningIsDown() {
        var m = monitor(BOTH);
        runs(m, ok(0), 1);

        clock.advance(Duration.ofMinutes(4));
        assertThat(m.health(Flow.INVOICES).status()).isEqualTo("UP");
        clock.advance(Duration.ofMinutes(2));

        assertThat(m.health(Flow.INVOICES).down()).isTrue();
        assertThat(m.health(Flow.INVOICES).reason()).contains("no run since", "scheduler stuck");
    }

    @Test
    void aDisabledFlowIsOffAndNeverDown() {
        var m = monitor(Map.of());

        clock.advance(Duration.ofHours(2));

        assertThat(m.flows()).allSatisfy((name, h) -> assertThat(h.status()).isEqualTo("OFF"));
        assertThat(new SyncHealthIndicator(m).health().getStatus()).isEqualTo(Status.UP);
        assertThat(registry.get("printflow.odoo.sync.up").tag("flow", "invoices").gauge().value()).isNaN();
    }

    @Test
    void anAlertThatCannotBeSentNeverBreaksTheSync() {
        var m = new SyncMonitor(ALERT, (s, b) -> { throw new IllegalStateException("SMTP down"); }, registry, clock, BOTH);

        runs(m, down("Odoo unreachable"), 3);   // must not throw

        assertThat(m.health(Flow.INVOICES).down()).isTrue();
    }

    @Test
    void metricsFollowTheRuns() {
        var m = monitor(BOTH);
        var invoices = List.of(
                new InvoiceStatus("PF-1", 6, "INV/2026/00001", PaymentStatus.PARTIAL, "posted", "partial", new BigDecimal("4104.00"), new BigDecimal("2104.00"), null),
                new InvoiceStatus("PF-2", 7, null, PaymentStatus.DRAFT, "draft", "not_paid", new BigDecimal("6840.00"), new BigDecimal("6840.00"), null));

        m.invoicesRun(ok(2), new PaymentSnapshot(T0, invoices));
        runs(m, down("Odoo unreachable"), 3);

        assertThat(registry.get("printflow.odoo.new.invoices").counter().count()).isEqualTo(2);
        assertThat(registry.get("printflow.odoo.sync.runs").tags("flow", "invoices", "result", "success").counter().count()).isEqualTo(1);
        assertThat(registry.get("printflow.odoo.sync.runs").tags("flow", "invoices", "result", "failure").counter().count()).isEqualTo(3);
        assertThat(registry.get("printflow.odoo.sync.consecutive.failures").tag("flow", "invoices").gauge().value()).isEqualTo(3);
        assertThat(registry.get("printflow.odoo.sync.up").tag("flow", "invoices").gauge().value()).isZero();
        assertThat(registry.get("printflow.odoo.sync.up").tag("flow", "purchasing").gauge().value()).isEqualTo(1);
        assertThat(registry.get("printflow.odoo.sync.last.success").tag("flow", "invoices").gauge().value()).isEqualTo(T0.getEpochSecond());
        assertThat(registry.get("printflow.odoo.outstanding.amount").gauge().value()).isEqualTo(2104.0);
        assertThat(registry.get("printflow.odoo.invoices").tag("status", "partial").gauge().value()).isEqualTo(1);
        assertThat(registry.get("printflow.odoo.invoices").tag("status", "paid").gauge().value()).isZero();
        assertThat(registry.get("printflow.odoo.sync.duration").tag("flow", "invoices").timer().count()).isEqualTo(4);
    }
}
