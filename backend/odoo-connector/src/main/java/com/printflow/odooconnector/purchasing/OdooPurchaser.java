package com.printflow.odooconnector.purchasing;

import com.printflow.odooconnector.odoo.OdooClient;
import com.printflow.odooconnector.odoo.OdooException;
import com.printflow.odooconnector.printflow.PrintFlowModel.StockAlert;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static com.printflow.odooconnector.odoo.OdooValues.money;
import static com.printflow.odooconnector.odoo.OdooValues.toInt;
import static java.util.Map.entry;

/**
 * Odoo side of flow F3, through the official JSON-RPC API only.
 * <ul>
 *   <li>The material is copied as a purchase-only product (reference = PrintFlow SKU); PrintFlow stays its owner.</li>
 *   <li>Suppliers are Odoo's (CADRAGE §7 Q4): the product's first vendor (Purchase tab). None -> nothing is invented.</li>
 *   <li>Requests for quotation are created as drafts: the buyer checks and sends them, never the connector.</li>
 * </ul>
 */
@Component
public class OdooPurchaser {

    static final String ORIGIN = "PrintFlow : alerte stock";
    private static final DateTimeFormatter ODOO_DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);

    /** PrintFlow unit -> name of the standard Odoo unit (English name: unit names are translated in the UI). */
    private static final Map<String, String> UNITS = Map.ofEntries(
            entry("pcs", "Units"), entry("pc", "Units"), entry("u", "Units"), entry("unit", "Units"), entry("units", "Units"),
            entry("piece", "Units"), entry("pièce", "Units"), entry("roll", "Units"), entry("rouleau", "Units"),
            entry("l", "L"), entry("litre", "L"), entry("liter", "L"),
            entry("kg", "kg"), entry("g", "g"), entry("m", "m"));

    /** The Odoo copy of a PrintFlow material. */
    record Product(int id, int templateId, String sku, String label, int purchaseUomId, List<Integer> purchaseTaxIds) {}

    /** The vendor Odoo has for a product: first line of its Purchase tab (product.supplierinfo). */
    record Vendor(int partnerId, String name, BigDecimal minQty, BigDecimal price) {}

    /** One material to order from a vendor. */
    record Need(StockAlert alert, Product product, Vendor vendor, BigDecimal quantity, List<String> warnings) {}

    /** A draft request for quotation created in Odoo. */
    record Rfq(int id, String name, BigDecimal amountTotal) {}

    private final OdooClient odoo;
    private final Map<String, Integer> uomIds = new ConcurrentHashMap<>();

    public OdooPurchaser(OdooClient odoo) {
        this.odoo = odoo;
    }

    /** Finds the Odoo copy of the material by its SKU, creates it if missing, keeps its name in line with PrintFlow. */
    Product ensureProduct(StockAlert a, List<String> warnings) {
        Product p = findProduct(a);
        if (p != null) return p;
        int uom = uom(a, warnings);
        odoo.executeKw("product.product", "create", List.of(Map.of(
                "name", a.name(),
                "default_code", a.sku(),
                "detailed_type", "consu",
                "sale_ok", false,
                "purchase_ok", true,
                "uom_id", uom,
                "uom_po_id", uom,
                // Internal notes only: description_purchase would be printed on the RFQ sent to the vendor.
                "description", "<p>Matière PrintFlow " + escape(a.sku())
                        + " : copie créée par le connecteur. Nom, unité et seuil se modifient dans PrintFlow.</p>")), Map.of());
        p = findProduct(a);
        if (p == null) throw new OdooException("Product " + a.sku() + " created but not found again in Odoo");
        return p;
    }

    private Product findProduct(StockAlert a) {
        Object rows = odoo.executeKw("product.product", "search_read", List.of(List.of(List.of("default_code", "=", a.sku()))),
                Map.of("fields", List.of("name", "product_tmpl_id", "uom_po_id", "supplier_taxes_id"), "limit", 1,
                        "context", Map.of("active_test", false)));
        if (!(rows instanceof List<?> l) || l.isEmpty()) return null;
        Map<?, ?> m = (Map<?, ?>) l.get(0);
        int id = toInt(m.get("id"));
        if (!a.name().equals(m.get("name"))) {
            odoo.executeKw("product.product", "write", List.of(List.of(id), Map.of("name", a.name())), Map.of());
        }
        List<Integer> taxes = new ArrayList<>();
        if (m.get("supplier_taxes_id") instanceof List<?> t) t.forEach(x -> taxes.add(toInt(x)));
        return new Product(id, toInt(((List<?>) m.get("product_tmpl_id")).get(0)), a.sku(), "[" + a.sku() + "] " + a.name(),
                toInt(((List<?>) m.get("uom_po_id")).get(0)), taxes);
    }

    private int uom(StockAlert a, List<String> warnings) {
        String unit = a.unit() == null ? "" : a.unit().trim().toLowerCase(Locale.ROOT);
        String name = UNITS.get(unit);
        if (name == null) {
            name = "Units";
            warnings.add("Unit '" + a.unit() + "' of " + a.sku() + " has no Odoo equivalent here: counted in Units");
        }
        return uomIds.computeIfAbsent(name, n -> {
            Object ids = odoo.executeKw("uom.uom", "search", List.of(List.of(List.of("name", "=", n))),
                    Map.of("limit", 1, "context", Map.of("lang", "en_US")));
            if (!(ids instanceof List<?> l) || l.isEmpty()) throw new OdooException("Unit of measure '" + n + "' not found in Odoo");
            return toInt(l.get(0));
        });
    }

    /**
     * Has anybody already asked for this product since the material was last restocked (any state, even cancelled:
     * the buyer's cancellation is respected until the next receipt)? since = null: never restocked, any request counts.
     */
    boolean requestedSince(Product p, Instant since) {
        List<Object> domain = new ArrayList<>();
        domain.add(List.of("product_id", "=", p.id()));
        if (since != null) domain.add(List.of("create_date", ">", ODOO_DATETIME.format(since)));
        return toInt(odoo.executeKw("purchase.order.line", "search_count", List.of(domain), Map.of())) > 0;
    }

    /** The product's first vendor in Odoo (Purchase tab order), or null when the buyer has not defined one yet. */
    Vendor vendorFor(Product p) {
        Object rows = odoo.executeKw("product.supplierinfo", "search_read", List.of(List.of(List.of("product_tmpl_id", "=", p.templateId()))),
                Map.of("fields", List.of("partner_id", "min_qty", "price"), "order", "sequence, id", "limit", 1));
        if (!(rows instanceof List<?> l) || l.isEmpty()) return null;
        Map<?, ?> m = (Map<?, ?>) l.get(0);
        List<?> partner = (List<?>) m.get("partner_id");
        return new Vendor(toInt(partner.get(0)), String.valueOf(partner.get(1)), money(m.get("min_qty")), money(m.get("price")));
    }

    /** One draft request for quotation for one vendor, one line per material, with the stock situation in the notes. */
    Rfq createRfq(List<Need> needs) {
        Vendor vendor = needs.get(0).vendor();
        List<Object> lines = new ArrayList<>();
        StringBuilder notes = new StringBuilder("<p>Demande de prix préparée par le connecteur PrintFlow : stock sous le seuil d'alerte.</p><ul>");
        for (Need n : needs) {
            lines.add(List.of(0, 0, Map.of(
                    "product_id", n.product().id(),
                    "name", n.product().label(),
                    "product_qty", n.quantity(),
                    "product_uom", n.product().purchaseUomId(),
                    "price_unit", n.vendor().price() == null ? BigDecimal.ZERO : n.vendor().price(),
                    "taxes_id", List.of(List.of(6, 0, n.product().purchaseTaxIds())))));
            StockAlert a = n.alert();
            notes.append("<li>").append(escape(n.product().label() + " : disponible " + plain(a.available()) + " " + a.unit()
                    + ", seuil " + plain(a.minThreshold()) + " " + a.unit() + ", proposé " + plain(n.quantity()) + " " + a.unit())).append("</li>");
        }
        notes.append("</ul><p>Quantités proposées : à vérifier avant l'envoi au fournisseur.</p>");
        int id = toInt(odoo.executeKw("purchase.order", "create", List.of(Map.of(
                "partner_id", vendor.partnerId(),
                "origin", ORIGIN,
                "notes", notes.toString(),
                "order_line", lines)), Map.of()));
        Map<?, ?> m = (Map<?, ?>) ((List<?>) odoo.executeKw("purchase.order", "read", List.of(List.of(id)),
                Map.of("fields", List.of("name", "amount_total")))).get(0);
        return new Rfq(id, String.valueOf(m.get("name")), money(m.get("amount_total")));
    }

    /** PrintFlow text inside Odoo HTML fields: only &lt; &gt; &amp; and quotes are escaped (accents stay readable). */
    private static String escape(String text) {
        return HtmlUtils.htmlEscape(text, "UTF-8");
    }

    private static String plain(BigDecimal v) {
        return v == null ? "?" : v.stripTrailingZeros().toPlainString();
    }
}
