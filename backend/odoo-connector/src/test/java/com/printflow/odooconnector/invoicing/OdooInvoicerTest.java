package com.printflow.odooconnector.invoicing;

import com.printflow.odooconnector.odoo.OdooClient;
import com.printflow.odooconnector.odoo.OdooException;
import com.printflow.odooconnector.odoo.OdooProperties;
import com.printflow.odooconnector.printflow.PrintFlowModel.Customer;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderDetail;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderLine;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderSummary;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Invoicing rules, checked against a fake Odoo that records every call (no network). */
class OdooInvoicerTest {

    private static final InvoicingProperties HT_DRAFT = new InvoicingProperties(false, false);

    /** Fake Odoo answering like Odoo 17 (many2one = [id, name], empty = false). */
    static class FakeOdoo extends OdooClient {
        final List<String> calls = new ArrayList<>();
        Integer existingInvoice;
        Map<String, Object> existingPartner;
        Integer taxIncludedId;
        double untaxed = 3420.0;
        Map<String, Object> createdPartner, partnerWrite, createdInvoice;

        FakeOdoo() { super(new OdooProperties(false, "http://fake-odoo", "db", "user", "pw"), RestClient.builder()); }

        @Override
        @SuppressWarnings("unchecked")
        public Object executeKw(String model, String method, List<?> args, Map<String, ?> kwargs) {
            calls.add(model + "." + method);
            return switch (model + "." + method) {
                case "account.move.search" -> existingInvoice == null ? List.of() : List.of(existingInvoice);
                case "res.partner.search_read" -> existingPartner == null ? List.of() : List.of(existingPartner);
                case "res.partner.create" -> { createdPartner = (Map<String, Object>) args.get(0); yield 42; }
                case "res.partner.write" -> { partnerWrite = (Map<String, Object>) args.get(1); yield true; }
                case "res.country.search" -> List.of(146);
                case "res.company.search_read" -> List.of(Map.of("account_sale_tax_id", List.of(1, "20% 80")));
                case "account.tax.search" -> taxIncludedId == null ? List.of() : List.of(taxIncludedId);
                case "account.move.create" -> { createdInvoice = (Map<String, Object>) args.get(0); yield 7; }
                case "account.move.action_post" -> true;
                case "account.move.read" -> List.of(Map.of("name", "/", "state", calls.contains("account.move.action_post") ? "posted" : "draft",
                        "amount_untaxed", untaxed, "amount_tax", untaxed * 0.2, "amount_total", untaxed * 1.2));
                default -> throw new AssertionError("unexpected Odoo call " + model + "." + method);
            };
        }
    }

    static OrderDetail atlasOrder() {
        var order = new OrderSummary(UUID.randomUUID(), "PF-2026-36BAE7F7", UUID.randomUUID(), "DELIVERED",
                new BigDecimal("3420.00"), Instant.parse("2026-12-07T20:23:45Z"));
        return new OrderDetail(order, List.of(
                new OrderLine(UUID.randomUUID(), "T-shirt coton 180g / TS-180-M-BLA", 80, new BigDecimal("42.75"))));
    }

    static Customer atlas(String ice) {
        return new Customer(UUID.randomUUID(), "C-ATLAS", "BUSINESS", "Atlas Trail & Outdoor SARL",
                "achats@atlastrail.ma", "+212 524 30 40 50", ice);
    }

    @Test
    void createsTheCustomerAndADraftInvoiceWithMoroccanVat() {
        var odoo = new FakeOdoo();

        InvoiceResult r = new OdooInvoicer(odoo, HT_DRAFT).invoice(atlasOrder(), atlas("002987654000012"));

        assertThat(r.status()).isEqualTo(InvoiceResult.Status.CREATED);
        assertThat(r.invoiceState()).isEqualTo("draft");
        assertThat(r.amountUntaxed()).isEqualByComparingTo("3420");
        assertThat(r.amountTax()).isEqualByComparingTo("684");
        assertThat(r.amountTotal()).isEqualByComparingTo("4104");
        assertThat(r.warnings()).isEmpty();
        assertThat(odoo.createdPartner).containsEntry("ref", "C-ATLAS").containsEntry("company_registry", "002987654000012")
                .containsEntry("is_company", true).containsEntry("country_id", 146).containsEntry("lang", "fr_FR");
        assertThat(odoo.createdInvoice).containsEntry("move_type", "out_invoice").containsEntry("partner_id", 42)
                .containsEntry("invoice_origin", "PF-2026-36BAE7F7");
        @SuppressWarnings("unchecked")
        Map<String, Object> line = (Map<String, Object>) ((List<?>) ((List<?>) odoo.createdInvoice.get("invoice_line_ids")).get(0)).get(2);
        assertThat(line).containsEntry("quantity", 80).containsEntry("price_unit", new BigDecimal("42.75"))
                .containsEntry("tax_ids", List.of(List.of(6, 0, List.of(1))));
        assertThat(odoo.calls).doesNotContain("account.move.action_post");
    }

    @Test
    void neverInvoicesTheSameOrderTwice() {
        var odoo = new FakeOdoo();
        odoo.existingInvoice = 5;

        InvoiceResult r = new OdooInvoicer(odoo, HT_DRAFT).invoice(atlasOrder(), atlas("002987654000012"));

        assertThat(r.status()).isEqualTo(InvoiceResult.Status.ALREADY_INVOICED);
        assertThat(r.invoiceId()).isEqualTo(5);
        assertThat(odoo.calls).doesNotContain("account.move.create", "res.partner.create", "res.partner.write");
    }

    @Test
    void reusesTheExistingCustomerAndOnlyWritesWhatChanged() {
        var odoo = new FakeOdoo();
        odoo.existingPartner = new HashMap<>(Map.of("id", 42, "name", "Atlas (ancien nom)", "ref", "C-ATLAS",
                "email", "achats@atlastrail.ma", "phone", "+212 524 30 40 50", "is_company", true,
                "country_id", List.of(146, "Maroc"), "company_registry", "002987654000012"));

        new OdooInvoicer(odoo, HT_DRAFT).invoice(atlasOrder(), atlas("002987654000012"));

        assertThat(odoo.calls).doesNotContain("res.partner.create");
        assertThat(odoo.partnerWrite).isEqualTo(Map.of("name", "Atlas Trail & Outdoor SARL"));
        assertThat(odoo.createdInvoice).containsEntry("partner_id", 42);
    }

    @Test
    void anInvalidIceIsLeftOutWithAWarningInsteadOfBlockingTheInvoice() {
        var odoo = new FakeOdoo();

        InvoiceResult r = new OdooInvoicer(odoo, HT_DRAFT).invoice(atlasOrder(), atlas("12345"));

        assertThat(r.status()).isEqualTo(InvoiceResult.Status.CREATED);
        assertThat(odoo.createdPartner).doesNotContainKey("company_registry");
        assertThat(r.warnings()).anySatisfy(w -> assertThat(w).contains("15 digits"));
    }

    @Test
    void aTotalThatDoesNotMatchPrintFlowIsReported() {
        var odoo = new FakeOdoo();
        odoo.untaxed = 3000.0;

        InvoiceResult r = new OdooInvoicer(odoo, HT_DRAFT).invoice(atlasOrder(), atlas("002987654000012"));

        assertThat(r.warnings()).anySatisfy(w -> assertThat(w).contains("Amount mismatch"));
    }

    @Test
    void autoPostValidatesTheInvoice() {
        var odoo = new FakeOdoo();

        InvoiceResult r = new OdooInvoicer(odoo, new InvoicingProperties(false, true)).invoice(atlasOrder(), atlas("002987654000012"));

        assertThat(odoo.calls).contains("account.move.action_post");
        assertThat(r.invoiceState()).isEqualTo("posted");
    }

    @Test
    void pricesIncludingTaxNeedATaxIncludedRateInOdoo() {
        var odoo = new FakeOdoo();

        assertThatThrownBy(() -> new OdooInvoicer(odoo, new InvoicingProperties(true, false)).invoice(atlasOrder(), atlas(null)))
                .isInstanceOf(OdooException.class)
                .hasMessageContaining("tax-included");
        assertThat(odoo.calls).doesNotContain("account.move.create");
    }
}
