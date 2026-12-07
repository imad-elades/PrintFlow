package com.printflow.odooconnector.invoicing;

import com.printflow.odooconnector.printflow.PrintFlowModel.OrderSummary;
import com.printflow.odooconnector.printflow.PrintFlowReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Flow F1: every DELIVERED order of PrintFlow gets exactly one invoice in Odoo.
 * <ul>
 *   <li>No state of its own: Odoo is the memory (invoice_origin = order number), so a restart never duplicates.</li>
 *   <li>Orders already invoiced are skipped after one batch question to Odoo, without reading their details.</li>
 *   <li>One failing order never stops the others (same rule as the team's SourceWatcher); it is retried next run.</li>
 * </ul>
 */
@Component
public class InvoiceSync {
    private static final Logger log = LoggerFactory.getLogger(InvoiceSync.class);

    private final PrintFlowReader printflow;
    private final OdooInvoicer invoicer;

    public InvoiceSync(PrintFlowReader printflow, OdooInvoicer invoicer) {
        this.printflow = printflow;
        this.invoicer = invoicer;
    }

    public List<InvoiceResult> syncDeliveredOrders() {
        List<OrderSummary> delivered = printflow.deliveredOrders();
        Set<String> done = invoicer.alreadyInvoiced(delivered.stream().map(OrderSummary::orderNumber).toList());
        List<InvoiceResult> results = new ArrayList<>();
        for (OrderSummary order : delivered) {
            results.add(done.contains(order.orderNumber()) ? InvoiceResult.alreadyInvoiced(order.orderNumber()) : sync(order));
        }
        return results;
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
