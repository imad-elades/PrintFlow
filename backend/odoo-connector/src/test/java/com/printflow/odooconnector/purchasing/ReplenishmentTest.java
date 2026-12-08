package com.printflow.odooconnector.purchasing;

import com.printflow.odooconnector.odoo.OdooException;
import com.printflow.odooconnector.printflow.InventoryReader;
import com.printflow.odooconnector.printflow.PrintFlowModel.StockAlert;
import com.printflow.odooconnector.printflow.PrintFlowProperties;
import com.printflow.odooconnector.purchasing.OdooPurchaser.Need;
import com.printflow.odooconnector.purchasing.OdooPurchaser.Product;
import com.printflow.odooconnector.purchasing.OdooPurchaser.Rfq;
import com.printflow.odooconnector.purchasing.OdooPurchaser.Vendor;
import com.printflow.odooconnector.purchasing.ReplenishmentResult.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ReplenishmentTest {

    private static final PurchasingProperties FACTOR_2 = new PurchasingProperties(true, null);
    private static final Vendor INKS = new Vendor(77, "Encres Démo SARL", BigDecimal.ONE, new BigDecimal("180.00"));
    private static final Vendor FILMS = new Vendor(78, "DTF Consommables Démo", BigDecimal.ONE, new BigDecimal("950.00"));

    static StockAlert alert(String sku, String available, String threshold) {
        return new StockAlert(UUID.randomUUID(), sku, "Matière " + sku, "L", new BigDecimal(available), BigDecimal.ZERO,
                new BigDecimal(available), new BigDecimal(threshold));
    }

    /** Fake inventory-service: the given alerts; no material was ever restocked. */
    static class FakeInventory extends InventoryReader {
        final List<StockAlert> alerts;

        FakeInventory(StockAlert... alerts) {
            super(new PrintFlowProperties(new PrintFlowProperties.Services("o", "c", "k", "i"),
                    new PrintFlowProperties.Auth("bot-user", "t", null, "s", "u", "p")), RestClient.builder());
            this.alerts = List.of(alerts);
        }

        @Override public List<StockAlert> stockAlerts() { return alerts; }
        @Override public Instant lastReceipt(UUID materialId) { return null; }
    }

    /** Fake Odoo purchasing: vendors and existing requests per SKU, failures on demand, records the RFQs. */
    static class FakeOdoo extends OdooPurchaser {
        final Map<String, Vendor> vendors = new HashMap<>();
        final Set<String> alreadyRequested = new HashSet<>();
        final Set<String> brokenProducts = new HashSet<>();
        final Set<Integer> brokenVendors = new HashSet<>();
        final List<List<String>> rfqs = new ArrayList<>();

        FakeOdoo() { super(null); }

        @Override Product ensureProduct(StockAlert a, List<String> warnings) {
            if (brokenProducts.contains(a.sku())) throw new OdooException("Odoo refused product " + a.sku());
            return new Product(a.sku().hashCode(), 1, a.sku(), "[" + a.sku() + "]", 10, List.of());
        }
        @Override boolean requestedSince(Product p, Instant since) { return alreadyRequested.contains(p.sku()); }
        @Override Vendor vendorFor(Product p) { return vendors.get(p.sku()); }
        @Override Rfq createRfq(List<Need> needs) {
            int vendor = needs.get(0).vendor().partnerId();
            if (brokenVendors.contains(vendor)) throw new OdooException("Odoo unreachable");
            rfqs.add(needs.stream().map(n -> n.alert().sku()).toList());
            return new Rfq(100 + vendor, "P000" + rfqs.size(), BigDecimal.TEN);
        }
    }

    @Test
    void materialsOfTheSameVendorShareOneDraftRequest() {
        var odoo = new FakeOdoo();
        odoo.vendors.putAll(Map.of("INK-WHITE-1L", INKS, "INK-MAGENTA-1L", INKS, "FILM-DTF-ROLL", FILMS));

        var results = new Replenishment(new FakeInventory(alert("INK-WHITE-1L", "6", "10"), alert("FILM-DTF-ROLL", "2", "3"),
                alert("INK-MAGENTA-1L", "4", "8")), odoo, FACTOR_2).run();

        assertThat(odoo.rfqs).containsExactlyInAnyOrder(List.of("INK-WHITE-1L", "INK-MAGENTA-1L"), List.of("FILM-DTF-ROLL"));
        assertThat(results).extracting(ReplenishmentResult::sku).containsExactly("FILM-DTF-ROLL", "INK-MAGENTA-1L", "INK-WHITE-1L");
        assertThat(results).allSatisfy(r -> assertThat(r.status()).isEqualTo(Status.RFQ_CREATED));
        assertThat(results.get(2).quantity()).isEqualByComparingTo("14");
        assertThat(results.get(2).vendor()).isEqualTo("Encres Démo SARL");
        assertThat(PurchaseReport.of(Instant.now(), 1, results).rfqCreated()).isEqualTo(2);
    }

    @Test
    void aMaterialAlreadyRequestedSinceItsLastReceiptIsLeftAlone() {
        var odoo = new FakeOdoo();
        odoo.vendors.put("INK-WHITE-1L", INKS);
        odoo.alreadyRequested.add("INK-WHITE-1L");

        var results = new Replenishment(new FakeInventory(alert("INK-WHITE-1L", "6", "10")), odoo, FACTOR_2).run();

        assertThat(odoo.rfqs).isEmpty();
        assertThat(results).singleElement().extracting(ReplenishmentResult::status).isEqualTo(Status.ALREADY_REQUESTED);
    }

    @Test
    void withoutAVendorInOdooNothingIsInventedAndTheBuyerIsTold() {
        var odoo = new FakeOdoo();

        var results = new Replenishment(new FakeInventory(alert("INK-WHITE-1L", "6", "10")), odoo, FACTOR_2).run();

        assertThat(odoo.rfqs).isEmpty();
        assertThat(results).singleElement().satisfies(r -> {
            assertThat(r.status()).isEqualTo(Status.NO_SUPPLIER);
            assertThat(r.message()).contains("onglet Achats");
        });
    }

    @Test
    void oneFailingMaterialOrVendorDoesNotStopTheOthers() {
        var odoo = new FakeOdoo();
        odoo.vendors.putAll(Map.of("INK-WHITE-1L", INKS, "INK-MAGENTA-1L", INKS, "FILM-DTF-ROLL", FILMS));
        odoo.brokenProducts.add("INK-MAGENTA-1L");
        odoo.brokenVendors.add(FILMS.partnerId());

        var results = new Replenishment(new FakeInventory(alert("INK-WHITE-1L", "6", "10"), alert("INK-MAGENTA-1L", "4", "8"),
                alert("FILM-DTF-ROLL", "2", "3")), odoo, FACTOR_2).run();

        assertThat(odoo.rfqs).containsExactly(List.of("INK-WHITE-1L"));
        assertThat(results).extracting(ReplenishmentResult::sku, ReplenishmentResult::status).containsExactly(
                org.assertj.core.groups.Tuple.tuple("FILM-DTF-ROLL", Status.FAILED),
                org.assertj.core.groups.Tuple.tuple("INK-MAGENTA-1L", Status.FAILED),
                org.assertj.core.groups.Tuple.tuple("INK-WHITE-1L", Status.RFQ_CREATED));
        var report = PurchaseReport.of(Instant.now(), 1, results);
        assertThat(report.failed()).isEqualTo(2);
        assertThat(report.details()).hasSize(3);
    }

    /** Back to factor x threshold, rounded up, at least the vendor's minimum and at least 1. */
    @ParameterizedTest(name = "available {0}, threshold {1}, factor {2}, vendor min {3} -> {4}")
    @CsvSource({
            "6,   10, 2,   1,  14",
            "4,   8,  2,   1,  12",
            "6,   10, 2,   20, 20",
            "6,   10, 1.5, 1,  9",
            "0.5, 3,  2,   1,  6",
            "0,   0,  2,   1,  1",
            "6,   10, 2,   2.5, 14"})
    void proposedQuantity(String available, String threshold, String factor, String vendorMin, String expected) {
        var replenishment = new Replenishment(null, null, new PurchasingProperties(true, new BigDecimal(factor)));
        var vendor = new Vendor(1, "v", new BigDecimal(vendorMin), BigDecimal.ZERO);

        BigDecimal q = replenishment.quantity(alert("X", available, threshold), vendor);

        assertThat(q).isEqualByComparingTo(expected);
        assertThat(q.scale()).as("plain number in JSON").isZero();
    }
}
