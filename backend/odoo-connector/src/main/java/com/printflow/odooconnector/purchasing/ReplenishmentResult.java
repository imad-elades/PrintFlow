package com.printflow.odooconnector.purchasing;

import java.math.BigDecimal;
import java.util.List;

/**
 * Outcome of one stock alert in flow F3.
 *
 * @param quantity proposed quantity, in the material's unit (RFQ_CREATED only)
 * @param rfq      Odoo reference of the request for quotation (RFQ_CREATED only), e.g. P00003
 * @param message  what to do (NO_SUPPLIER) or what went wrong (FAILED)
 */
public record ReplenishmentResult(String sku, Status status, BigDecimal quantity, String unit, String vendor,
                                  String rfq, Integer rfqId, List<String> warnings, String message) {

    public enum Status {
        /** A draft request for quotation now asks the vendor for this material. */
        RFQ_CREATED,
        /** A request already exists since the last receipt of this material (any state): nothing done. */
        ALREADY_REQUESTED,
        /** No vendor defined in Odoo for this product: the buyer has to add one (Purchase tab). Nothing invented. */
        NO_SUPPLIER,
        /** Could not be handled this time; retried on the next run. */
        FAILED
    }

    static ReplenishmentResult of(String sku, Status status, String message) {
        return new ReplenishmentResult(sku, status, null, null, null, null, null, List.of(), message);
    }
}
