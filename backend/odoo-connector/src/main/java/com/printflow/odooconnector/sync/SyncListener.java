package com.printflow.odooconnector.sync;

import com.printflow.odooconnector.payment.PaymentSnapshot;
import com.printflow.odooconnector.purchasing.PurchaseReport;

/** Told about every finished run (supervision). Must not throw; the scheduler guards it anyway. */
public interface SyncListener {

    /** A F1/F2 run ended; {@code payments} is the payment view kept after it (the previous one if the run failed). */
    void invoicesRun(SyncReport report, PaymentSnapshot payments);

    /** A F3 run ended. */
    void purchasesRun(PurchaseReport report);

    SyncListener NONE = new SyncListener() {
        @Override public void invoicesRun(SyncReport report, PaymentSnapshot payments) { }
        @Override public void purchasesRun(PurchaseReport report) { }
    };
}
