package com.printflow.odooconnector;

import com.printflow.odooconnector.odoo.OdooClient;
import com.printflow.odooconnector.odoo.OdooException;
import com.printflow.odooconnector.odoo.OdooProperties;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.net.ServerSocket;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class HttpTimeoutsTest {

    @Test
    void aServerThatNeverAnswersFailsFastInsteadOfFreezingTheSync() throws Exception {
        // The OS accepts the TCP connection (backlog) but nobody ever answers: a hung Odoo or PrintFlow.
        try (ServerSocket silent = new ServerSocket(0)) {
            RestClient.Builder builder = RestClient.builder();
            new HttpTimeouts(Duration.ofSeconds(1), Duration.ofMillis(300)).customize(builder);
            var odoo = new OdooClient(new OdooProperties(true, "http://localhost:" + silent.getLocalPort(), "db", "u", "pw"), builder);

            assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                    assertThatThrownBy(odoo::authenticate)
                            .isInstanceOf(OdooException.class)
                            .hasMessageContaining("unreachable"));
        }
    }
}
