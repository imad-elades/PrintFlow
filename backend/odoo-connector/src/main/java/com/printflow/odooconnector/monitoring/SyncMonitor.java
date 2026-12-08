package com.printflow.odooconnector.monitoring;

import com.printflow.odooconnector.invoicing.InvoiceResult;
import com.printflow.odooconnector.odoo.OdooProperties;
import com.printflow.odooconnector.payment.PaymentSnapshot;
import com.printflow.odooconnector.payment.PaymentStatus;
import com.printflow.odooconnector.purchasing.PurchaseReport;
import com.printflow.odooconnector.purchasing.PurchasingProperties;
import com.printflow.odooconnector.purchasing.ReplenishmentResult;
import com.printflow.odooconnector.sync.SyncListener;
import com.printflow.odooconnector.sync.SyncProperties;
import com.printflow.odooconnector.sync.SyncReport;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Supervision of the synchronisation, one state per flow (F1/F2 invoices, F3 purchasing).
 * <ul>
 *   <li>A run fails when it could not start (Odoo or PrintFlow unreachable) or when an order / a material failed.
 *       Warnings (customer without address, material without vendor) are not failures.</li>
 *   <li>After {@link AlertProperties#afterFailures()} failed runs in a row the flow is DOWN: one alert (log ERROR and a
 *       mail to ODOO_ALERT_EMAIL), then one recovery mail at the first good run. One incident = two mails at most.</li>
 *   <li>A flow that has not run for a long time (5 cadences, at least 5 minutes) is DOWN too: the scheduler is stuck.</li>
 *   <li>Everything is also exposed as Prometheus metrics (/actuator/prometheus) and in /actuator/health ("sync").</li>
 * </ul>
 */
@Component
public class SyncMonitor implements SyncListener {
    private static final Logger log = LoggerFactory.getLogger(SyncMonitor.class);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm:ss", Locale.FRANCE);
    private static final Duration MIN_STALE = Duration.ofMinutes(5);
    private static final int STALE_CADENCES = 5;
    private static final int LISTED_FAILURES = 5;

    public enum Flow {
        INVOICES("invoices", "F1/F2 : factures et paiements"),
        PURCHASING("purchasing", "F3 : demandes de prix");

        public final String tag;
        final String label;

        Flow(String tag, String label) { this.tag = tag; this.label = label; }
    }

    /**
     * What the operator sees for one flow.
     *
     * @param status OFF (flow disabled), STARTING (no run yet), UP, FAILING (failed, alert threshold not reached), DOWN
     */
    public record FlowHealth(String status, String reason, int consecutiveFailures, Instant failingSince,
                             Instant lastRunAt, Instant lastSuccessAt, String lastError) {
        public boolean down() { return "DOWN".equals(status); }
    }

    private static final class State {
        volatile int consecutiveFailures;
        volatile Instant failingSince;
        volatile Instant lastRunAt;
        volatile Instant lastSuccessAt;
        volatile String lastError;
        volatile boolean alerted;
    }

    private final AlertProperties alert;
    private final AlertSender sender;
    private final Clock clock;
    private final Instant startedAt;
    private final Map<Flow, Duration> active;
    private final Map<Flow, State> states = new EnumMap<>(Flow.class);
    private final Map<Flow, Timer> durations = new EnumMap<>(Flow.class);
    private final Map<Flow, Counter> successes = new EnumMap<>(Flow.class);
    private final Map<Flow, Counter> failures = new EnumMap<>(Flow.class);
    private final Counter newInvoices;
    private final Counter newRfqs;
    private volatile PaymentSnapshot.Summary receivables;

    @Autowired
    public SyncMonitor(AlertProperties alert, AlertMailer mailer, MeterRegistry registry, OdooProperties odoo,
                       PurchasingProperties purchasing, SyncProperties sync) {
        this(alert, mailer, registry, Clock.systemUTC(), activeFlows(odoo, purchasing, sync));
    }

    /** @param active the flows that run, with their cadence (a flow absent from the map is off) */
    public SyncMonitor(AlertProperties alert, AlertSender sender, MeterRegistry registry, Clock clock, Map<Flow, Duration> active) {
        this.alert = alert;
        this.sender = sender;
        this.clock = clock;
        this.startedAt = clock.instant();
        this.active = Map.copyOf(active);
        this.newInvoices = Counter.builder("printflow.odoo.new.invoices")
                .description("Invoices created in Odoo for delivered PrintFlow orders (F1)").register(registry);
        this.newRfqs = Counter.builder("printflow.odoo.new.rfqs")
                .description("Requests for quotation created in Odoo from PrintFlow stock alerts (F3)").register(registry);
        for (Flow f : Flow.values()) {
            State s = new State();
            states.put(f, s);
            Gauge.builder("printflow.odoo.sync.up", this, m -> m.upValue(f)).tag("flow", f.tag)
                    .description("1 = synchronising, 0 = down (alert raised), NaN = flow off").register(registry);
            Gauge.builder("printflow.odoo.sync.consecutive.failures", s, x -> x.consecutiveFailures).tag("flow", f.tag)
                    .description("Failed runs in a row").register(registry);
            Gauge.builder("printflow.odoo.sync.last.success", s, x -> x.lastSuccessAt == null ? Double.NaN : x.lastSuccessAt.toEpochMilli() / 1000.0)
                    .tag("flow", f.tag).baseUnit("seconds").description("Time of the last good run (Unix time)").register(registry);
            durations.put(f, Timer.builder("printflow.odoo.sync.duration").tag("flow", f.tag)
                    .description("Duration of the runs").register(registry));
            successes.put(f, Counter.builder("printflow.odoo.sync.runs").tags("flow", f.tag, "result", "success").register(registry));
            failures.put(f, Counter.builder("printflow.odoo.sync.runs").tags("flow", f.tag, "result", "failure").register(registry));
        }
        Gauge.builder("printflow.odoo.outstanding.amount", this, m -> m.receivables == null ? Double.NaN : m.receivables.outstandingAmount().doubleValue())
                .description("Still to collect on the invoices of delivered orders, MAD (F2)").register(registry);
        for (PaymentStatus st : PaymentStatus.values()) {
            Gauge.builder("printflow.odoo.invoices", this, m -> m.receivables == null ? Double.NaN : m.receivables.byStatus().getOrDefault(st, 0))
                    .tag("status", st.name().toLowerCase(Locale.ROOT))
                    .description("Invoices of delivered orders by payment status (F2)").register(registry);
        }
    }

    private static Map<Flow, Duration> activeFlows(OdooProperties odoo, PurchasingProperties purchasing, SyncProperties sync) {
        Map<Flow, Duration> m = new EnumMap<>(Flow.class);
        if (odoo.enabled()) {
            m.put(Flow.INVOICES, Duration.ofMillis(sync.intervalMs()));
            if (purchasing.enabled()) m.put(Flow.PURCHASING, Duration.ofMillis(sync.purchaseIntervalMs()));
        }
        return m;
    }

    @Override
    public void invoicesRun(SyncReport r, PaymentSnapshot payments) {
        if (payments != null) receivables = payments.summary();
        newInvoices.increment(r.created());
        String problem = r.runError();
        if (problem == null && r.failed() > 0) {
            problem = failed(r.failed(), "order(s)", r.details().stream()
                    .filter(d -> d.status() == InvoiceResult.Status.FAILED)
                    .map(d -> d.orderNumber() + ": " + d.error()).toList());
        }
        record(Flow.INVOICES, r.durationMs(), problem, r.created() == 0
                ? "Aucune facture n'était en attente : tout est à jour."
                : r.created() + " facture(s) en attente créée(s) à ce passage.");
    }

    @Override
    public void purchasesRun(PurchaseReport r) {
        newRfqs.increment(r.rfqCreated());
        String problem = r.runError();
        if (problem == null && r.failed() > 0) {
            problem = failed(r.failed(), "material(s)", r.details().stream()
                    .filter(d -> d.status() == ReplenishmentResult.Status.FAILED)
                    .map(d -> d.sku() + ": " + d.message()).toList());
        }
        record(Flow.PURCHASING, r.durationMs(), problem, r.rfqCreated() == 0
                ? "Aucune demande de prix n'était en attente : tout est à jour."
                : r.rfqCreated() + " demande(s) de prix en attente créée(s) à ce passage.");
    }

    private static String failed(int count, String what, List<String> items) {
        String listed = items.stream().limit(LISTED_FAILURES).collect(Collectors.joining("; "));
        return count + " " + what + " failed: " + listed + (items.size() > LISTED_FAILURES ? "; ..." : "");
    }

    private void record(Flow f, long durationMs, String problem, String doneNote) {
        durations.get(f).record(Duration.ofMillis(Math.max(0, durationMs)));
        Instant now = clock.instant();
        String subject = null;
        String body = null;
        synchronized (this) {
            State s = states.get(f);
            s.lastRunAt = now;
            if (problem == null) {
                successes.get(f).increment();
                if (s.alerted) {
                    log.info("RECOVERED: {} synchronises again (down since {})", f.label, s.failingSince);
                    subject = "[PrintFlow → Odoo] RÉTABLI : " + f.label;
                    body = recoveryMail(f, s, now, doneNote);
                }
                s.consecutiveFailures = 0;
                s.failingSince = null;
                s.lastError = null;
                s.alerted = false;
                s.lastSuccessAt = now;
            } else {
                failures.get(f).increment();
                s.consecutiveFailures++;
                if (s.failingSince == null) s.failingSince = now;
                s.lastError = problem;
                if (s.consecutiveFailures >= alert.afterFailures() && !s.alerted) {
                    s.alerted = true;
                    log.error("ALERT: {} has failed {} runs in a row since {}: {}", f.label, s.consecutiveFailures, s.failingSince, problem);
                    subject = "[PrintFlow → Odoo] ALERTE : " + f.label + " en échec";
                    body = alertMail(f, s);
                }
            }
        }
        if (subject != null) {
            try {
                sender.send(subject, body);
            } catch (RuntimeException e) {
                log.warn("Alert could not be sent: {}", e.getMessage());
            }
        }
    }

    public synchronized FlowHealth health(Flow f) {
        State s = states.get(f);
        Duration cadence = active.get(f);
        if (cadence == null) return new FlowHealth("OFF", "flow disabled", 0, null, null, null, null);
        Instant now = clock.instant();
        Duration staleAfter = max(cadence.multipliedBy(STALE_CADENCES), MIN_STALE);
        Instant reference = s.lastRunAt != null ? s.lastRunAt : startedAt;
        String status;
        String reason = null;
        if (s.consecutiveFailures >= alert.afterFailures()) {
            status = "DOWN";
            reason = s.consecutiveFailures + " failed runs in a row since " + s.failingSince;
        } else if (Duration.between(reference, now).compareTo(staleAfter) > 0) {
            status = "DOWN";
            reason = (s.lastRunAt == null ? "no run since start-up " : "no run since ") + reference + " (scheduler stuck?)";
        } else if (s.consecutiveFailures > 0) {
            status = "FAILING";
            reason = s.consecutiveFailures + " failed run(s), alert after " + alert.afterFailures();
        } else {
            status = s.lastRunAt == null ? "STARTING" : "UP";
        }
        return new FlowHealth(status, reason, s.consecutiveFailures, s.failingSince, s.lastRunAt, s.lastSuccessAt, s.lastError);
    }

    /** Every flow, for /status and /actuator/health. */
    public Map<String, FlowHealth> flows() {
        Map<String, FlowHealth> m = new LinkedHashMap<>();
        for (Flow f : Flow.values()) m.put(f.tag, health(f));
        return m;
    }

    private double upValue(Flow f) {
        FlowHealth h = health(f);
        if ("OFF".equals(h.status())) return Double.NaN;
        return h.down() ? 0 : 1;
    }

    private String alertMail(Flow f, State s) {
        Duration cadence = active.get(f);
        return """
                Bonjour,

                Le connecteur PrintFlow → Odoo n'arrive plus à synchroniser « %s » :
                %d passages de suite en échec, depuis le %s.

                Dernière erreur :
                  %s

                Ce que fait le connecteur : il réessaie tout seul à chaque passage (toutes les %s).
                Rien n'est perdu ni créé en double : tout ce qui attend sera traité dès que la cause sera réglée.

                À vérifier, dans cet ordre :
                  1. Odoo répond-il ? (page de connexion d'Odoo)
                  2. PrintFlow répond-il ? (services order, customer, catalog, inventory ; Keycloak)
                  3. Journal du connecteur : docker compose -f docker-compose.odoo.yml logs --tail 50 odoo-connector
                  4. État détaillé : GET /status du connecteur (lastRun.details, purchasing.lastRun.details)

                Un second message vous préviendra quand la synchronisation sera rétablie.

                --
                Connecteur PrintFlow → Odoo (message automatique, ODOO_ALERT_EMAIL)
                """.formatted(f.label, s.consecutiveFailures, when(s.failingSince), s.lastError, human(cadence));
    }

    private String recoveryMail(Flow f, State s, Instant now, String doneNote) {
        Duration down = Duration.between(s.failingSince, now);
        return """
                Bonjour,

                La synchronisation « %s » fonctionne de nouveau depuis le %s.

                Incident : du %s au %s (%s, %d passages en échec).
                Dernière erreur pendant l'incident :
                  %s

                %s

                --
                Connecteur PrintFlow → Odoo (message automatique, ODOO_ALERT_EMAIL)
                """.formatted(f.label, when(now), when(s.failingSince), when(now), human(down), s.consecutiveFailures,
                s.lastError, doneNote);
    }

    private String when(Instant t) {
        return WHEN.format(t.atZone(alert.zone())) + " (" + alert.zone().getId() + ")";
    }

    private static String human(Duration d) {
        long s = d.toSeconds();
        if (s < 60) return s + " s";
        if (s < 3600) return (s / 60) + " min" + (s % 60 == 0 ? "" : " " + (s % 60) + " s");
        return (s / 3600) + " h " + (s % 3600 / 60) + " min";
    }

    private static Duration max(Duration a, Duration b) { return a.compareTo(b) >= 0 ? a : b; }
}
