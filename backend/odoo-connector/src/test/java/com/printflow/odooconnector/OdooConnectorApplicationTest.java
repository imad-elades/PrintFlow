package com.printflow.odooconnector;

import com.printflow.odooconnector.odoo.OdooProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class OdooConnectorApplicationTest {

    @Autowired OdooProperties odoo;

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
}
