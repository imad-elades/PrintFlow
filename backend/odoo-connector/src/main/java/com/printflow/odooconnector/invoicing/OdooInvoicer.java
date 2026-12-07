package com.printflow.odooconnector.invoicing;

import com.printflow.odooconnector.odoo.OdooClient;
import com.printflow.odooconnector.odoo.OdooException;
import com.printflow.odooconnector.printflow.PrintFlowModel.Customer;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderDetail;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderLine;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Turns one delivered PrintFlow order into a customer invoice in Odoo (CADRAGE flow F1).
 * <ul>
 *   <li>Idempotent: the PrintFlow order number is the invoice's source document (invoice_origin); an order that
 *       already has an invoice in Odoo, in any state (even cancelled by the accountant), is never invoiced again.</li>
 *   <li>The customer is a copy of PrintFlow's master data, found by its PrintFlow code (partner ref) and kept up to date.</li>
 *   <li>Moroccan ICE goes to company_registry (l10n_ma); Odoo refuses anything but 15 digits, so an invalid ICE is
 *       left out with a warning instead of blocking the invoice.</li>
 * </ul>
 */
@Component
public class OdooInvoicer {

    private static final String MOVE = "account.move";
    private static final String PARTNER = "res.partner";
    private static final String LANG = "fr_FR";

    private final OdooClient odoo;
    private final InvoicingProperties rules;
    private volatile Integer saleTaxId;
    private volatile Integer moroccoId;

    public OdooInvoicer(OdooClient odoo, InvoicingProperties rules) {
        this.odoo = odoo;
        this.rules = rules;
    }

    public InvoiceResult invoice(OrderDetail detail, Customer customer) {
        String orderNumber = detail.order().orderNumber();
        List<String> warnings = new ArrayList<>();

        Integer existing = findInvoiceFor(orderNumber);
        if (existing != null) {
            return describe(existing, orderNumber, InvoiceResult.Status.ALREADY_INVOICED, warnings);
        }
        if (detail.items() == null || detail.items().isEmpty()) {
            throw new OdooException("Order " + orderNumber + " has no lines: nothing to invoice");
        }

        int partnerId = upsertPartner(customer, warnings);
        int taxId = saleTax();
        List<Object> lines = new ArrayList<>();
        for (OrderLine line : detail.items()) {
            lines.add(List.of(0, 0, Map.of(
                    "name", line.description() == null || line.description().isBlank() ? "Article" : line.description(),
                    "quantity", Objects.requireNonNull(line.quantity(), "quantity"),
                    "price_unit", Objects.requireNonNull(line.unitPrice(), "unitPrice"),
                    "tax_ids", List.of(List.of(6, 0, List.of(taxId))))));
        }
        Map<String, Object> invoice = Map.of(
                "move_type", "out_invoice",
                "partner_id", partnerId,
                "invoice_origin", orderNumber,
                "ref", orderNumber,
                "narration", "Commande PrintFlow " + orderNumber + " livrée. Facture générée par le connecteur PrintFlow.",
                "invoice_line_ids", lines);
        int invoiceId = toInt(odoo.executeKw(MOVE, "create", List.of(invoice), Map.of()));
        if (rules.autoPost()) {
            odoo.executeKw(MOVE, "action_post", List.of(List.of(invoiceId)), Map.of());
        }

        InvoiceResult result = describe(invoiceId, orderNumber, InvoiceResult.Status.CREATED, warnings);
        checkAmounts(detail, result, warnings);
        return result;
    }

    /** Odoo's figures must match PrintFlow's total (HT or TTC depending on the rule), else a human should look. */
    private void checkAmounts(OrderDetail detail, InvoiceResult r, List<String> warnings) {
        BigDecimal expected = detail.order().totalAmount();
        BigDecimal actual = rules.pricesIncludeTax() ? r.amountTotal() : r.amountUntaxed();
        if (expected != null && actual != null && expected.subtract(actual).abs().compareTo(new BigDecimal("0.01")) > 0) {
            warnings.add("Amount mismatch: PrintFlow total " + expected + " MAD vs Odoo "
                    + (rules.pricesIncludeTax() ? "total" : "untaxed") + " " + actual + " MAD");
        }
    }

    /**
     * Which of these PrintFlow orders already have an invoice in Odoo, in one search per 200 orders
     * (so a run does not re-read every order of the history in PrintFlow).
     */
    public Set<String> alreadyInvoiced(List<String> orderNumbers) {
        Set<String> done = new HashSet<>();
        for (int i = 0; i < orderNumbers.size(); i += 200) {
            List<String> chunk = orderNumbers.subList(i, Math.min(i + 200, orderNumbers.size()));
            Object rows = odoo.executeKw(MOVE, "search_read", List.of(List.of(
                    List.of("move_type", "=", "out_invoice"),
                    List.of("invoice_origin", "in", chunk))), Map.of("fields", List.of("invoice_origin")));
            if (rows instanceof List<?> l) {
                for (Object row : l) {
                    done.add(String.valueOf(((Map<?, ?>) row).get("invoice_origin")));
                }
            }
        }
        return done;
    }

    private Integer findInvoiceFor(String orderNumber) {
        Object ids = odoo.executeKw(MOVE, "search", List.of(List.of(
                List.of("move_type", "=", "out_invoice"),
                List.of("invoice_origin", "=", orderNumber))), Map.of("limit", 1));
        return ids instanceof List<?> l && !l.isEmpty() ? toInt(l.get(0)) : null;
    }

    private InvoiceResult describe(int invoiceId, String orderNumber, InvoiceResult.Status status, List<String> warnings) {
        Map<?, ?> m = (Map<?, ?>) ((List<?>) odoo.executeKw(MOVE, "read", List.of(List.of(invoiceId)),
                Map.of("fields", List.of("name", "state", "amount_untaxed", "amount_tax", "amount_total")))).get(0);
        return new InvoiceResult(orderNumber, status, invoiceId, String.valueOf(m.get("state")),
                money(m.get("amount_untaxed")), money(m.get("amount_tax")), money(m.get("amount_total")), warnings, null);
    }

    /** Creates the customer copy, or refreshes it when PrintFlow's data changed. PrintFlow stays the owner. */
    private int upsertPartner(Customer c, List<String> warnings) {
        Map<String, Object> values = new HashMap<>();
        values.put("name", c.displayName());
        values.put("ref", c.customerCode());
        values.put("email", c.email() == null ? false : c.email());
        values.put("phone", c.phone() == null ? false : c.phone());
        values.put("is_company", "BUSINESS".equals(c.type()));
        values.put("country_id", morocco());
        if (c.ice() != null && !c.ice().isBlank()) {
            if (c.ice().matches("\\d{15}")) {
                values.put("company_registry", c.ice());
            } else {
                warnings.add("ICE '" + c.ice() + "' of customer " + c.customerCode() + " is not 15 digits: left out (fix it in PrintFlow)");
            }
        }

        Object found = odoo.executeKw(PARTNER, "search_read", List.of(List.of(List.of("ref", "=", c.customerCode()))),
                Map.of("fields", new ArrayList<>(values.keySet()), "limit", 1, "context", Map.of("active_test", false)));
        if (found instanceof List<?> l && !l.isEmpty()) {
            Map<?, ?> current = (Map<?, ?>) l.get(0);
            int id = toInt(current.get("id"));
            Map<String, Object> changed = new HashMap<>();
            values.forEach((k, v) -> { if (!sameValue(current.get(k), v)) changed.put(k, v); });
            if (!changed.isEmpty()) {
                odoo.executeKw(PARTNER, "write", List.of(List.of(id), changed), Map.of());
            }
            return id;
        }
        values.put("lang", LANG);
        values.put("comment", "Fiche copiée depuis PrintFlow (customer-service), qui en reste le maître : la modifier dans PrintFlow.");
        return toInt(odoo.executeKw(PARTNER, "create", List.of(values), Map.of()));
    }

    /** Odoo returns many2one fields as [id, "name"] and empty fields as false. */
    private static boolean sameValue(Object odooValue, Object wanted) {
        if (odooValue instanceof List<?> l && !l.isEmpty()) odooValue = l.get(0);
        if (odooValue instanceof Number a && wanted instanceof Number b) return a.intValue() == b.intValue();
        return Objects.equals(odooValue, wanted);
    }

    private int saleTax() {
        Integer id = saleTaxId;
        if (id != null) return id;
        if (rules.pricesIncludeTax()) {
            Object ids = odoo.executeKw("account.tax", "search", List.of(List.of(
                    List.of("type_tax_use", "=", "sale"), List.of("amount", "=", 20), List.of("price_include", "=", true))),
                    Map.of("limit", 1));
            if (!(ids instanceof List<?> l) || l.isEmpty()) {
                throw new OdooException("ODOO_PRICES_INCLUDE_TAX=true but Odoo has no tax-included 20 % sale tax: "
                        + "create one in Odoo (Facturation > Configuration > Taxes) or keep prices excluding tax");
            }
            id = toInt(l.get(0));
        } else {
            List<?> companies = (List<?>) odoo.executeKw("res.company", "search_read", List.of(List.of()),
                    Map.of("fields", List.of("account_sale_tax_id"), "limit", 1));
            Object tax = companies.isEmpty() ? null : ((Map<?, ?>) companies.get(0)).get("account_sale_tax_id");
            if (!(tax instanceof List<?> t) || t.isEmpty()) {
                throw new OdooException("The Odoo company has no default sale tax (run infrastructure/odoo/init.sh)");
            }
            id = toInt(t.get(0));
        }
        saleTaxId = id;
        return id;
    }

    private int morocco() {
        Integer id = moroccoId;
        if (id != null) return id;
        Object ids = odoo.executeKw("res.country", "search", List.of(List.of(List.of("code", "=", "MA"))), Map.of("limit", 1));
        if (!(ids instanceof List<?> l) || l.isEmpty()) throw new OdooException("Country MA not found in Odoo");
        moroccoId = toInt(l.get(0));
        return moroccoId;
    }

    private static int toInt(Object o) {
        if (o instanceof Number n) return n.intValue();
        throw new OdooException("Unexpected Odoo answer, expected an id: " + o);
    }

    private static BigDecimal money(Object o) {
        return o instanceof Number n ? BigDecimal.valueOf(n.doubleValue()).setScale(2, RoundingMode.HALF_UP) : null;
    }
}
