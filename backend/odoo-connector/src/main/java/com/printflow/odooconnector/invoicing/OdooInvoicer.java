package com.printflow.odooconnector.invoicing;

import com.printflow.odooconnector.odoo.OdooClient;
import com.printflow.odooconnector.odoo.OdooException;
import com.printflow.odooconnector.printflow.PrintFlowModel.Address;
import com.printflow.odooconnector.printflow.PrintFlowModel.Customer;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderDetail;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderLine;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static com.printflow.odooconnector.odoo.OdooValues.money;
import static com.printflow.odooconnector.odoo.OdooValues.toInt;

/**
 * Turns one delivered PrintFlow order into a customer invoice in Odoo (CADRAGE flow F1).
 * <ul>
 *   <li>Idempotent: the PrintFlow order number is the invoice's source document (invoice_origin); an order that
 *       already has an invoice in Odoo, in any state (even cancelled by the accountant), is never invoiced again.</li>
 *   <li>The customer is a copy of PrintFlow's master data, found by its PrintFlow code (partner ref) and kept up to date,
 *       with its billing address (a legal mention of the invoice).</li>
 *   <li>Moroccan ICE goes to company_registry (l10n_ma); Odoo refuses anything but 15 digits, so an invalid ICE is
 *       left out with a warning instead of blocking the invoice.</li>
 *   <li>A customer without payment term in Odoo gets the default one (ODOO_PAYMENT_TERM_DAYS), so the due date means
 *       something; Odoo then applies the customer's term to each invoice. A term chosen by the accountant is kept.</li>
 * </ul>
 */
@Component
public class OdooInvoicer {

    private static final String MOVE = "account.move";
    private static final String PARTNER = "res.partner";
    private static final String LANG = "fr_FR";
    private static final String PAYMENT_TERM = "property_payment_term_id";
    private static final Set<String> MOROCCO = Set.of("ma", "maroc", "morocco", "المغرب");

    private final OdooClient odoo;
    private final InvoicingProperties rules;
    private volatile Integer saleTaxId;
    private volatile Integer moroccoId;
    private volatile Integer paymentTermId;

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
        Address a = c.billingAddress();
        if (a == null) {
            values.put("country_id", morocco());
            warnings.add("Customer " + c.customerCode() + " has no address in PrintFlow: the invoice shows none (add one in PrintFlow)");
        } else {
            values.put("street", a.street() == null ? false : a.street());
            values.put("zip", a.postalCode() == null ? false : a.postalCode());
            values.put("city", a.city() == null ? false : a.city());
            Integer country = country(a.country());
            if (country != null) {
                values.put("country_id", country);
            } else {
                warnings.add("Country '" + a.country() + "' of customer " + c.customerCode() + " not found in Odoo: left as it is");
            }
        }
        if (c.ice() != null && !c.ice().isBlank()) {
            if (c.ice().matches("\\d{15}")) {
                values.put("company_registry", c.ice());
            } else {
                warnings.add("ICE '" + c.ice() + "' of customer " + c.customerCode() + " is not 15 digits: left out (fix it in PrintFlow)");
            }
        }

        List<String> fields = new ArrayList<>(values.keySet());
        fields.add(PAYMENT_TERM);
        Object found = odoo.executeKw(PARTNER, "search_read", List.of(List.of(List.of("ref", "=", c.customerCode()))),
                Map.of("fields", fields, "limit", 1, "context", Map.of("active_test", false)));
        if (found instanceof List<?> l && !l.isEmpty()) {
            Map<?, ?> current = (Map<?, ?>) l.get(0);
            int id = toInt(current.get("id"));
            Map<String, Object> changed = new HashMap<>();
            values.forEach((k, v) -> { if (!sameValue(current.get(k), v)) changed.put(k, v); });
            if (!(current.get(PAYMENT_TERM) instanceof List<?> term) || term.isEmpty()) {
                changed.put(PAYMENT_TERM, paymentTerm());   // only when empty: the accountant's choice wins
            }
            if (!changed.isEmpty()) {
                odoo.executeKw(PARTNER, "write", List.of(List.of(id), changed), Map.of());
            }
            return id;
        }
        values.put("lang", LANG);
        values.put(PAYMENT_TERM, paymentTerm());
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

    /**
     * Odoo's payment term "100 % N days after the invoice date" (N = ODOO_PAYMENT_TERM_DAYS), found by its rule rather
     * than by its name (names are translated). Odoo ships 0, 15, 21, 30 and 45 days.
     */
    private int paymentTerm() {
        Integer id = paymentTermId;
        if (id != null) return id;
        int days = rules.paymentTermDays();
        Object rows = odoo.executeKw("account.payment.term.line", "search_read", List.of(List.of(
                        List.of("value", "=", "percent"), List.of("value_amount", "=", 100),
                        List.of("delay_type", "=", "days_after"), List.of("nb_days", "=", days))),
                Map.of("fields", List.of("payment_id")));
        List<Integer> candidates = new ArrayList<>();
        if (rows instanceof List<?> l) {
            for (Object row : l) {
                if (((Map<?, ?>) row).get("payment_id") instanceof List<?> term && !term.isEmpty()) candidates.add(toInt(term.get(0)));
            }
        }
        if (!candidates.isEmpty()) {
            // A term made of this single line (not "30 % now, balance at 30 days"); the oldest one if several.
            Object terms = odoo.executeKw("account.payment.term", "read", List.of(candidates), Map.of("fields", List.of("line_ids")));
            id = ((List<?>) terms).stream().map(t -> (Map<?, ?>) t)
                    .filter(t -> t.get("line_ids") instanceof List<?> lines && lines.size() == 1)
                    .map(t -> toInt(t.get("id"))).min(Integer::compare).orElse(null);
        }
        if (id == null) {
            throw new OdooException("Odoo has no payment term '100 % at " + days + " days': create it (Facturation > Configuration"
                    + " > Conditions de paiement) or set ODOO_PAYMENT_TERM_DAYS to 0, 15, 21, 30 or 45");
        }
        paymentTermId = id;
        return id;
    }

    /** PrintFlow stores the country as text ("Maroc"): Morocco directly, other countries by ISO code or name. */
    private Integer country(String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty() || MOROCCO.contains(t.toLowerCase(Locale.ROOT))) return morocco();
        List<Object> domain = List.of(t.length() == 2 ? List.of("code", "=", t.toUpperCase(Locale.ROOT)) : List.of("name", "=ilike", t));
        Object ids = odoo.executeKw("res.country", "search", List.of(domain), Map.of("limit", 1, "context", Map.of("lang", LANG)));
        return ids instanceof List<?> l && !l.isEmpty() ? toInt(l.get(0)) : null;
    }

    private int morocco() {
        Integer id = moroccoId;
        if (id != null) return id;
        Object ids = odoo.executeKw("res.country", "search", List.of(List.of(List.of("code", "=", "MA"))), Map.of("limit", 1));
        if (!(ids instanceof List<?> l) || l.isEmpty()) throw new OdooException("Country MA not found in Odoo");
        moroccoId = toInt(l.get(0));
        return moroccoId;
    }
}
