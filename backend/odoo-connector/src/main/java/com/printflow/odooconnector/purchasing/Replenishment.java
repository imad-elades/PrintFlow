package com.printflow.odooconnector.purchasing;

import com.printflow.odooconnector.printflow.InventoryReader;
import com.printflow.odooconnector.printflow.PrintFlowModel.StockAlert;
import com.printflow.odooconnector.purchasing.OdooPurchaser.Need;
import com.printflow.odooconnector.purchasing.OdooPurchaser.Product;
import com.printflow.odooconnector.purchasing.OdooPurchaser.Rfq;
import com.printflow.odooconnector.purchasing.OdooPurchaser.Vendor;
import com.printflow.odooconnector.purchasing.ReplenishmentResult.Status;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Flow F3: a material under its alert threshold in PrintFlow becomes a line of a draft request for quotation in Odoo.
 * <ul>
 *   <li>No state of its own (like F1): "already requested" = Odoo has a purchase line for the product created after
 *       the last receipt of the material in PrintFlow.</li>
 *   <li>One request per vendor, grouping its materials (as Odoo's own replenishment does).</li>
 *   <li>Proposed quantity = targetFactor x threshold - available, rounded up, at least the vendor's minimum.</li>
 *   <li>One failing material never stops the others; it is retried on the next run.</li>
 * </ul>
 */
@Component
public class Replenishment {
    private static final Logger log = LoggerFactory.getLogger(Replenishment.class);

    private final InventoryReader inventory;
    private final OdooPurchaser odoo;
    private final PurchasingProperties rules;
    /** Logs "no vendor" once per material, not every minute (operator view: /status). */
    private final Set<String> toldNoSupplier = ConcurrentHashMap.newKeySet();

    public Replenishment(InventoryReader inventory, OdooPurchaser odoo, PurchasingProperties rules) {
        this.inventory = inventory;
        this.odoo = odoo;
        this.rules = rules;
    }

    public List<ReplenishmentResult> run() {
        List<ReplenishmentResult> results = new ArrayList<>();
        Map<Integer, List<Need>> byVendor = new LinkedHashMap<>();
        for (StockAlert alert : inventory.stockAlerts()) {
            try {
                List<String> warnings = new ArrayList<>();
                Product product = odoo.ensureProduct(alert, warnings);
                if (odoo.requestedSince(product, inventory.lastReceipt(alert.materialId()))) {
                    results.add(new ReplenishmentResult(alert.sku(), Status.ALREADY_REQUESTED, null, alert.unit(), null, null, null, warnings, null));
                    continue;
                }
                Vendor vendor = odoo.vendorFor(product);
                if (vendor == null) {
                    results.add(noSupplier(alert));
                    continue;
                }
                toldNoSupplier.remove(alert.sku());
                byVendor.computeIfAbsent(vendor.partnerId(), k -> new ArrayList<>())
                        .add(new Need(alert, product, vendor, quantity(alert, vendor), warnings));
            } catch (RuntimeException e) {
                log.warn("Stock alert {} not handled, will retry: {}", alert.sku(), e.getMessage());
                results.add(ReplenishmentResult.of(alert.sku(), Status.FAILED, e.getMessage()));
            }
        }
        for (List<Need> needs : byVendor.values()) {
            results.addAll(request(needs));
        }
        results.sort(Comparator.comparing(ReplenishmentResult::sku));
        return results;
    }

    private List<ReplenishmentResult> request(List<Need> needs) {
        String vendor = needs.get(0).vendor().name();
        try {
            Rfq rfq = odoo.createRfq(needs);
            log.info("Request for quotation {} (draft) created in Odoo for {}: {}", rfq.name(), vendor,
                    needs.stream().map(n -> n.alert().sku() + " " + n.quantity().toPlainString() + " " + n.alert().unit()).toList());
            return needs.stream().map(n -> new ReplenishmentResult(n.alert().sku(), Status.RFQ_CREATED, n.quantity(), n.alert().unit(),
                    vendor, rfq.name(), rfq.id(), n.warnings(), null)).toList();
        } catch (RuntimeException e) {
            log.warn("Request for quotation to {} not created, will retry: {}", vendor, e.getMessage());
            return needs.stream().map(n -> ReplenishmentResult.of(n.alert().sku(), Status.FAILED, e.getMessage())).toList();
        }
    }

    private ReplenishmentResult noSupplier(StockAlert alert) {
        String todo = "No vendor for " + alert.sku() + " in Odoo: add one (Achats > Produits > " + alert.sku()
                + " > onglet Achats); the request will be prepared on the next run";
        if (toldNoSupplier.add(alert.sku())) log.info("Stock alert {}: {}", alert.sku(), todo);
        return ReplenishmentResult.of(alert.sku(), Status.NO_SUPPLIER, todo);
    }

    /** targetFactor x threshold - available, rounded up to a whole unit, never under the vendor's minimum nor under 1. */
    BigDecimal quantity(StockAlert a, Vendor v) {
        BigDecimal available = a.available() == null ? BigDecimal.ZERO : a.available();
        BigDecimal threshold = a.minThreshold() == null ? BigDecimal.ZERO : a.minThreshold();
        BigDecimal q = threshold.multiply(rules.targetFactor()).subtract(available).setScale(0, RoundingMode.CEILING);
        if (v.minQty() != null && q.compareTo(v.minQty()) < 0) q = v.minQty();
        return q.max(BigDecimal.ONE).setScale(0, RoundingMode.CEILING);   // scale 0: "10", never "1E+1" in JSON
    }
}
