package com.printflow.odooconnector.payment;

import com.printflow.odooconnector.odoo.OdooClient;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.printflow.odooconnector.odoo.OdooValues.date;
import static com.printflow.odooconnector.odoo.OdooValues.money;
import static com.printflow.odooconnector.odoo.OdooValues.text;
import static com.printflow.odooconnector.odoo.OdooValues.toInt;

/**
 * Reads, in one search per 200 orders, the Odoo invoices of PrintFlow orders (customer invoice whose source document,
 * invoice_origin, is the order number). One read serves both flows: F1 skips the orders found here, F2 shows their status.
 * Read-only on Odoo.
 */
@Component
public class InvoiceStatusReader {

    static final int CHUNK = 200;
    private static final List<String> FIELDS = List.of("invoice_origin", "name", "state", "payment_state",
            "amount_total", "amount_residual", "invoice_date_due");

    private final OdooClient odoo;

    public InvoiceStatusReader(OdooClient odoo) {
        this.odoo = odoo;
    }

    /** Order number -> its invoice in Odoo; orders without an invoice are absent. */
    public Map<String, InvoiceStatus> forOrders(List<String> orderNumbers) {
        Map<String, InvoiceStatus> found = new HashMap<>();
        for (int i = 0; i < orderNumbers.size(); i += CHUNK) {
            List<String> chunk = orderNumbers.subList(i, Math.min(i + CHUNK, orderNumbers.size()));
            Object rows = odoo.executeKw("account.move", "search_read", List.of(List.of(
                            List.of("move_type", "=", "out_invoice"),
                            List.of("invoice_origin", "in", chunk))),
                    Map.of("fields", FIELDS, "order", "id asc"));
            if (rows instanceof List<?> list) {
                for (Object row : list) {
                    InvoiceStatus inv = toStatus((Map<?, ?>) row);
                    found.merge(inv.orderNumber(), inv, InvoiceStatusReader::preferred);
                }
            }
        }
        return found;
    }

    /**
     * The connector creates one invoice per order, but the accountant may cancel it and invoice again by hand.
     * Rows come oldest first: the newest wins, except that a cancelled invoice never hides a live one.
     */
    private static InvoiceStatus preferred(InvoiceStatus older, InvoiceStatus newer) {
        boolean olderCancelled = older.status() == PaymentStatus.CANCELLED;
        boolean newerCancelled = newer.status() == PaymentStatus.CANCELLED;
        return newerCancelled && !olderCancelled ? older : newer;
    }

    private static InvoiceStatus toStatus(Map<?, ?> m) {
        String state = text(m.get("state"));
        String paymentState = text(m.get("payment_state"));
        // A draft has no legal number: usually "/", but the very first invoice of a journal shows a *proposed*
        // number (so the accountant can change the sequence format) that may still change. Shown once validated.
        String number = "draft".equals(state) || "/".equals(text(m.get("name"))) ? null : text(m.get("name"));
        return new InvoiceStatus(String.valueOf(m.get("invoice_origin")), toInt(m.get("id")), number,
                PaymentStatus.of(state, paymentState), state, paymentState,
                money(m.get("amount_total")), money(m.get("amount_residual")), date(m.get("invoice_date_due")));
    }
}
