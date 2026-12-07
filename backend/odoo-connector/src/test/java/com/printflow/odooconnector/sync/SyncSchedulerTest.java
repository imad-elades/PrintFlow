package com.printflow.odooconnector.sync;

import com.printflow.odooconnector.invoicing.InvoiceResult;
import com.printflow.odooconnector.invoicing.InvoiceSync;
import com.printflow.odooconnector.odoo.OdooProperties;
import com.printflow.odooconnector.printflow.PrintFlowException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class SyncSchedulerTest {

    private static final OdooProperties ON = new OdooProperties(true, "http://odoo", "db", "user", "pw");
    private static final OdooProperties OFF = new OdooProperties(false, null, null, null, null);

    private static InvoiceSync sync(Supplier<List<InvoiceResult>> run) {
        return new InvoiceSync(null, null) {
            @Override public List<InvoiceResult> syncDeliveredOrders() { return run.get(); }
        };
    }

    private static InvoiceResult result(String number, InvoiceResult.Status status, List<String> warnings) {
        return new InvoiceResult(number, status, 1, "draft", null, null, null, warnings, status == InvoiceResult.Status.FAILED ? "boom" : null);
    }

    @Test
    void disabledConnectorDoesNothingAtAll() {
        var scheduler = new SyncScheduler(OFF, sync(() -> { throw new AssertionError("must not sync when disabled"); }));

        scheduler.tick();

        assertThat(scheduler.lastReport()).isNull();
    }

    @Test
    void aRunIsCountedAndOnlyNoteworthyOrdersAreListed() {
        var scheduler = new SyncScheduler(ON, sync(() -> List.of(
                result("PF-1", InvoiceResult.Status.CREATED, List.of()),
                result("PF-2", InvoiceResult.Status.ALREADY_INVOICED, List.of()),
                result("PF-3", InvoiceResult.Status.FAILED, List.of()),
                result("PF-4", InvoiceResult.Status.ALREADY_INVOICED, List.of()))));

        scheduler.tick();

        SyncReport r = scheduler.lastReport();
        assertThat(r.delivered()).isEqualTo(4);
        assertThat(r.created()).isEqualTo(1);
        assertThat(r.alreadyInvoiced()).isEqualTo(2);
        assertThat(r.failed()).isEqualTo(1);
        assertThat(r.details()).extracting(InvoiceResult::orderNumber).containsExactly("PF-1", "PF-3");
        assertThat(r.runError()).isNull();
        assertThat(scheduler.createdSinceStart()).isEqualTo(1);
    }

    @Test
    void aRunThatCannotStartIsRecordedNotThrown() {
        var scheduler = new SyncScheduler(ON, sync(() -> { throw new PrintFlowException("PrintFlow unreachable: GET /api/orders"); }));

        scheduler.tick();   // must not throw: the next run will retry

        assertThat(scheduler.lastReport().runError()).contains("PrintFlow unreachable");
        assertThat(scheduler.createdSinceStart()).isZero();
    }
}
