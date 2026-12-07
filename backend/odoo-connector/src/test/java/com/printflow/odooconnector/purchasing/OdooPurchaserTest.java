package com.printflow.odooconnector.purchasing;

import com.printflow.odooconnector.odoo.OdooClient;
import com.printflow.odooconnector.odoo.OdooProperties;
import com.printflow.odooconnector.printflow.PrintFlowModel.StockAlert;
import com.printflow.odooconnector.purchasing.OdooPurchaser.Need;
import com.printflow.odooconnector.purchasing.OdooPurchaser.Product;
import com.printflow.odooconnector.purchasing.OdooPurchaser.Vendor;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Odoo side of F3, against a fake Odoo 17 that records every call (no network). */
class OdooPurchaserTest {

    /** Fake Odoo: products by SKU, units by English name, vendors, purchase lines, RFQs. */
    static class FakeOdoo extends OdooClient {
        final List<String> calls = new ArrayList<>();
        final Map<String, Map<String, Object>> productsBySku = new HashMap<>();
        Map<String, Object> createdProduct, productWrite, createdRfq;
        Map<?, ?> uomSearchKwargs;
        List<Object> searchCountDomain;
        int purchaseLines;
        List<Map<String, Object>> supplierinfo = List.of();

        FakeOdoo() { super(new OdooProperties(false, "http://fake-odoo", "db", "user", "pw"), RestClient.builder()); }

        @Override
        @SuppressWarnings("unchecked")
        public Object executeKw(String model, String method, List<?> args, Map<String, ?> kwargs) {
            calls.add(model + "." + method);
            return switch (model + "." + method) {
                case "product.product.search_read" -> {
                    String sku = (String) ((List<?>) ((List<?>) args.get(0)).get(0)).get(2);
                    Map<String, Object> p = productsBySku.get(sku);
                    yield p == null ? List.of() : List.of(p);
                }
                case "product.product.create" -> {
                    createdProduct = (Map<String, Object>) args.get(0);
                    productsBySku.put((String) createdProduct.get("default_code"), new HashMap<>(Map.of("id", 31,
                            "name", createdProduct.get("name"), "product_tmpl_id", List.of(41, "x"),
                            "uom_po_id", List.of(createdProduct.get("uom_po_id"), "u"), "supplier_taxes_id", List.of(53))));
                    yield 31;
                }
                case "product.product.write" -> { productWrite = (Map<String, Object>) args.get(1); yield true; }
                case "uom.uom.search" -> {
                    uomSearchKwargs = kwargs;
                    String name = (String) ((List<?>) ((List<?>) args.get(0)).get(0)).get(2);
                    yield List.of(switch (name) { case "Units" -> 1; case "L" -> 10; case "kg" -> 12; default -> 99; });
                }
                case "purchase.order.line.search_count" -> { searchCountDomain = (List<Object>) args.get(0); yield purchaseLines; }
                case "product.supplierinfo.search_read" -> supplierinfo;
                case "purchase.order.create" -> { createdRfq = (Map<String, Object>) args.get(0); yield 21; }
                case "purchase.order.read" -> List.of(Map.of("name", "P00001", "amount_total", 3360.0));
                default -> throw new AssertionError("unexpected Odoo call " + model + "." + method);
            };
        }
    }

    static StockAlert whiteInk() {
        return new StockAlert(UUID.randomUUID(), "INK-WHITE-1L", "Encre DTF Blanche 1L", "L",
                new BigDecimal("6"), BigDecimal.ZERO, new BigDecimal("6"), new BigDecimal("10"));
    }

    @Test
    void aNewMaterialBecomesAPurchaseOnlyProductInItsUnit() {
        var odoo = new FakeOdoo();
        List<String> warnings = new ArrayList<>();

        Product p = new OdooPurchaser(odoo).ensureProduct(whiteInk(), warnings);

        assertThat(odoo.createdProduct).containsEntry("default_code", "INK-WHITE-1L").containsEntry("name", "Encre DTF Blanche 1L")
                .containsEntry("detailed_type", "consu").containsEntry("sale_ok", false).containsEntry("purchase_ok", true)
                .containsEntry("uom_id", 10).containsEntry("uom_po_id", 10)
                .as("never printed on the vendor's RFQ").doesNotContainKey("description_purchase");
        assertThat(odoo.uomSearchKwargs.get("context")).isEqualTo(Map.of("lang", "en_US"));
        assertThat(p.id()).isEqualTo(31);
        assertThat(p.templateId()).isEqualTo(41);
        assertThat(p.label()).isEqualTo("[INK-WHITE-1L] Encre DTF Blanche 1L");
        assertThat(p.purchaseTaxIds()).containsExactly(53);
        assertThat(warnings).isEmpty();
    }

    @Test
    void anUnknownUnitIsCountedInUnitsWithAWarning() {
        var odoo = new FakeOdoo();
        var tube = new StockAlert(UUID.randomUUID(), "GLUE-TUBE", "Colle", "tube", BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.TEN);
        List<String> warnings = new ArrayList<>();

        new OdooPurchaser(odoo).ensureProduct(tube, warnings);

        assertThat(odoo.createdProduct).containsEntry("uom_id", 1);
        assertThat(warnings).singleElement().asString().contains("tube").contains("Units");
    }

    @Test
    void anExistingCopyIsReusedAndRenamedWhenPrintFlowRenamedIt() {
        var odoo = new FakeOdoo();
        odoo.productsBySku.put("INK-WHITE-1L", Map.of("id", 31, "name", "Encre blanche (ancien nom)",
                "product_tmpl_id", List.of(41, "x"), "uom_po_id", List.of(10, "L"), "supplier_taxes_id", List.of()));

        new OdooPurchaser(odoo).ensureProduct(whiteInk(), new ArrayList<>());

        assertThat(odoo.calls).doesNotContain("product.product.create");
        assertThat(odoo.productWrite).isEqualTo(Map.of("name", "Encre DTF Blanche 1L"));
    }

    @Test
    void alreadyRequestedMeansAPurchaseLineSinceTheLastReceipt() {
        var odoo = new FakeOdoo();
        var product = new Product(31, 41, "INK-WHITE-1L", "[INK-WHITE-1L] Encre", 10, List.of(53));
        var purchaser = new OdooPurchaser(odoo);

        odoo.purchaseLines = 1;
        assertThat(purchaser.requestedSince(product, Instant.parse("2026-12-07T20:23:37.899Z"))).isTrue();
        assertThat(odoo.searchCountDomain).containsExactly(List.of("product_id", "=", 31),
                List.of("create_date", ">", "2026-12-07 20:23:37"));

        odoo.purchaseLines = 0;
        assertThat(purchaser.requestedSince(product, null)).isFalse();
        assertThat(odoo.searchCountDomain).as("never restocked: any request counts").containsExactly(List.of("product_id", "=", 31));
    }

    @Test
    void theVendorIsTheFirstOfThePurchaseTabOrNone() {
        var odoo = new FakeOdoo();
        var product = new Product(31, 41, "INK-WHITE-1L", "x", 10, List.of());
        var purchaser = new OdooPurchaser(odoo);

        assertThat(purchaser.vendorFor(product)).isNull();

        odoo.supplierinfo = List.of(Map.of("partner_id", List.of(77, "Encres Démo SARL"), "min_qty", 5.0, "price", 180.0));
        assertThat(purchaser.vendorFor(product)).isEqualTo(new Vendor(77, "Encres Démo SARL", new BigDecimal("5.00"), new BigDecimal("180.00")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void oneDraftRequestPerVendorWithTheStockSituationInTheNotes() {
        var odoo = new FakeOdoo();
        var vendor = new Vendor(77, "Encres Démo SARL", BigDecimal.ONE, new BigDecimal("180.00"));
        var magenta = new StockAlert(UUID.randomUUID(), "INK-MAGENTA-1L", "Encre <Magenta> & co", "L",
                new BigDecimal("4"), BigDecimal.ZERO, new BigDecimal("4"), new BigDecimal("8"));
        var needs = List.of(
                new Need(whiteInk(), new Product(31, 41, "INK-WHITE-1L", "[INK-WHITE-1L] Encre DTF Blanche 1L", 10, List.of(53)), vendor, new BigDecimal("14"), List.of()),
                new Need(magenta, new Product(32, 42, "INK-MAGENTA-1L", "[INK-MAGENTA-1L] Encre <Magenta> & co", 10, List.of(53)), vendor, new BigDecimal("12"), List.of()));

        var rfq = new OdooPurchaser(odoo).createRfq(needs);

        assertThat(rfq.name()).isEqualTo("P00001");
        assertThat(odoo.createdRfq).containsEntry("partner_id", 77).containsEntry("origin", OdooPurchaser.ORIGIN);
        List<?> lines = (List<?>) odoo.createdRfq.get("order_line");
        assertThat(lines).hasSize(2);
        Map<String, Object> first = (Map<String, Object>) ((List<?>) lines.get(0)).get(2);
        assertThat(first).containsEntry("product_id", 31).containsEntry("product_qty", new BigDecimal("14"))
                .containsEntry("product_uom", 10).containsEntry("price_unit", new BigDecimal("180.00"))
                .containsEntry("taxes_id", List.of(List.of(6, 0, List.of(53))));
        assertThat((String) odoo.createdRfq.get("notes"))
                .contains("[INK-WHITE-1L] Encre DTF Blanche 1L : disponible 6 L, seuil 10 L, proposé 14 L")
                .as("PrintFlow text is escaped in Odoo's HTML notes").contains("Encre &lt;Magenta&gt; &amp; co").doesNotContain("<Magenta>");
        assertThat(odoo.calls).as("stays a draft: never confirmed nor sent by the connector")
                .doesNotContain("purchase.order.button_confirm", "purchase.order.action_rfq_send");
    }
}
