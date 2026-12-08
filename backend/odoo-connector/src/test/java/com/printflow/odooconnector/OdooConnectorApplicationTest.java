package com.printflow.odooconnector;

import com.printflow.odooconnector.odoo.OdooProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"ODOO_CONNECTOR_PASSWORD=odoo-secret-value", "ODOO_BOT_PASSWORD=bot-secret-value"})
@AutoConfigureMockMvc
@AutoConfigureObservability   // metrics export (Prometheus) is off by default in tests
class OdooConnectorApplicationTest {

    @Autowired OdooProperties odoo;
    @Autowired MockMvc http;

    @Test
    void startsDisabledByDefault() {
        assertThat(odoo.enabled()).isFalse();
    }

    @Test
    void enabledWithoutPasswordFailsFast() {
        assertThatThrownBy(() -> new OdooProperties(true, "http://odoo:8069", "printflow", "printflow-connector", " "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ODOO_CONNECTOR_PASSWORD");
    }

    @Test
    void toStringNeverLeaksThePassword() {
        var p = new OdooProperties(true, "http://odoo:8069", "printflow", "printflow-connector", "s3cret-value");
        assertThat(p.toString()).doesNotContain("s3cret-value");
    }

    @Test
    void statusSaysDisabledAndNeverShowsASecret() throws Exception {
        String body = http.perform(get("/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.printflowAuthMode").value("bot-user"))
                .andExpect(jsonPath("$.pricesIncludeTax").value(false))
                .andExpect(jsonPath("$.autoPost").value(false))
                .andExpect(jsonPath("$.paymentTermDays").value(30))
                .andExpect(jsonPath("$.purchasing.enabled").value(false))
                .andExpect(jsonPath("$.purchasing.targetFactor").value(2))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("odoo-secret-value", "bot-secret-value");
    }

    @Test
    void invoicesAreEmptyUntilAFirstRun() throws Exception {
        http.perform(get("/invoices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readAt").doesNotExist())
                .andExpect(jsonPath("$.invoices").isEmpty());
        http.perform(get("/status")).andExpect(jsonPath("$.payments").doesNotExist());
    }

    @Test
    void statusTellsHowTheFlowsAreSupervised() throws Exception {
        http.perform(get("/status"))
                .andExpect(jsonPath("$.intervalSeconds").value(15))
                .andExpect(jsonPath("$.purchasing.intervalSeconds").value(300))
                .andExpect(jsonPath("$.monitoring.alertAfterFailures").value(3))
                .andExpect(jsonPath("$.monitoring.alertEmail").doesNotExist())
                .andExpect(jsonPath("$.monitoring.flows.invoices.status").value("OFF"))
                .andExpect(jsonPath("$.monitoring.flows.purchasing.status").value("OFF"));
    }

    @Test
    void healthShowsTheSyncAndLivenessStaysApart() throws Exception {
        http.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.sync.status").value("UP"))
                .andExpect(jsonPath("$.components.mail").doesNotExist());
        http.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void prometheusExposesTheSyncMetrics() throws Exception {
        String body = http.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("printflow_odoo_sync_up{application=\"odoo-connector\",flow=\"invoices\"}",
                "printflow_odoo_new_invoices_total", "printflow_odoo_new_rfqs_total", "printflow_odoo_sync_last_success_seconds",
                "printflow_odoo_outstanding_amount", "printflow_odoo_sync_runs_total");
        assertThat(body).doesNotContain("odoo-secret-value", "bot-secret-value");
    }

    @Test
    void byDefaultThePagesAreOpenForTheLocalOperator() throws Exception {
        http.perform(get("/status")).andExpect(status().isOk());
        http.perform(get("/invoices")).andExpect(status().isOk());
        http.perform(get("/actuator/prometheus")).andExpect(status().isOk());
    }
}
