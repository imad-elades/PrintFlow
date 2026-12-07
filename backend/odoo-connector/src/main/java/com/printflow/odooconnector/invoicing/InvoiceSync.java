package com.printflow.odooconnector.invoicing;

import com.printflow.odooconnector.payment.InvoiceStatus;
import com.printflow.odooconnector.payment.InvoiceStatusReader;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderSummary;
import com.printflow.odooconnector.printflow.PrintFlowReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * One run over the DELIVERED orders of PrintFlow.
 * <ul>
 *   <li>F1: every delivered order gets exactly one invoice in Odoo. No state of its own: Odoo is the memory
 *       (invoice_origin = order number), so a restart never duplicates.</li>
 *   <li>One batch read of Odoo tells which orders are already invoiced (skipped without reading their details)
 *       and, for F2, where each of their invoices stands (draft, unpaid, paid...).</li>
 *   <li>One failing order never stops the others (same rule as the team's SourceWatcher); it is retried next run.</li>
 * </ul>
 */
@Component
public class InvoiceSync {
    private static final Logger log = LoggerFactory.getLogger(InvoiceSync.class);

    /** What a run did (F1) and the invoices of the delivered orders as Odoo sees them (F2), sorted by order number. */
    public record Outcome(List<InvoiceResult> results, List<InvoiceStatus> invoices) {}

    private final PrintFlowReader printflow;
    private final OdooInvoicer invoicer;
    private final InvoiceStatusReader invoices;

    public InvoiceSync(PrintFlowReader printflow, OdooInvoicer invoicer, InvoiceStatusReader invoices) {
        this.printflow = printflow;
        this.invoicer = invoicer;
        this.invoices = invoices;
    }

    public Outcome syncDeliveredOrders() {
        List<OrderSummary> delivered = printflow.deliveredOrders();
        List<String> numbers = delivered.stream().map(OrderSummary::orderNumber).toList();
        Map<String, InvoiceStatus> known = invoices.forOrders(numbers);

        List<InvoiceResult> results = new ArrayList<>();
        for (OrderSummary order : delivered) {
            results.add(known.containsKey(order.orderNumber()) ? InvoiceResult.alreadyInvoiced(order.orderNumber()) : sync(order));
        }
        if (results.stream().anyMatch(r -> r.status() == InvoiceResult.Status.CREATED)) {
            known = reread(numbers, known);
        }
        return new Outcome(results, known.values().stream().sorted(Comparator.comparing(InvoiceStatus::orderNumber)).toList());
    }

    /** F2 view including the invoices just created. If Odoo fails right now, the run still counts: they appear next run. */
    private Map<String, InvoiceStatus> reread(List<String> numbers, Map<String, InvoiceStatus> before) {
        try {
            return invoices.forOrders(numbers);
        } catch (RuntimeException e) {
            log.warn("Invoice statuses not refreshed after this run, next run will: {}", e.getMessage());
            return before;
        }
    }

    InvoiceResult sync(OrderSummary order) {
        try {
            InvoiceResult r = invoicer.invoice(printflow.order(order.id()), printflow.customer(order.customerId()));
            if (r.status() == InvoiceResult.Status.CREATED) {
                log.info("Invoice created in Odoo for order {}: id={} state={} untaxed={} tax={} total={} MAD",
                        r.orderNumber(), r.invoiceId(), r.invoiceState(), r.amountUntaxed(), r.amountTax(), r.amountTotal());
            }
            r.warnings().forEach(w -> log.warn("Order {}: {}", r.orderNumber(), w));
            return r;
        } catch (RuntimeException e) {
            log.warn("Order {} not invoiced, will retry: {}", order.orderNumber(), e.getMessage());
            return InvoiceResult.failed(order.orderNumber(), e.getMessage());
        }
    }
}
