package com.printflow.odooconnector.odoo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.twice;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Specification of OdooClient (Odoo external API over JSON-RPC, same protocol as infrastructure/odoo/verify.py).
 * A fake Odoo server (MockRestServiceServer) checks the exact JSON sent and returns Odoo-shaped answers.
 */
class OdooClientTest {

    private static final String ODOO = "http://odoo.test";
    private final OdooProperties props = new OdooProperties(true, ODOO, "printflow", "printflow-connector", "pw");

    private MockRestServiceServer odoo;
    private OdooClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        odoo = MockRestServiceServer.bindTo(builder).build();
        client = new OdooClient(props, builder);
    }

    private static String result(String json) {
        return "{\"jsonrpc\":\"2.0\",\"id\":null,\"result\":" + json + "}";
    }

    private void expectAuthenticateReturning(String uid) {
        odoo.expect(once(), requestTo(ODOO + "/jsonrpc"))
            .andExpect(jsonPath("$.params.service").value("common"))
            .andExpect(jsonPath("$.params.method").value("authenticate"))
            .andRespond(withSuccess(result(uid), MediaType.APPLICATION_JSON));
    }

    @Test
    void authenticateSendsJsonRpcCallAndReturnsTheUid() {
        odoo.expect(requestTo(ODOO + "/jsonrpc"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(jsonPath("$.jsonrpc").value("2.0"))
            .andExpect(jsonPath("$.method").value("call"))
            .andExpect(jsonPath("$.params.service").value("common"))
            .andExpect(jsonPath("$.params.method").value("authenticate"))
            .andExpect(jsonPath("$.params.args[0]").value("printflow"))
            .andExpect(jsonPath("$.params.args[1]").value("printflow-connector"))
            .andExpect(jsonPath("$.params.args[2]").value("pw"))
            .andRespond(withSuccess(result("6"), MediaType.APPLICATION_JSON));

        assertThat(client.authenticate()).isEqualTo(6);
        odoo.verify();
    }

    @Test
    void wrongCredentialsBecomeAnOdooException() {
        // Odoo does not raise on a bad password: authenticate simply returns false.
        expectAuthenticateReturning("false");

        assertThatThrownBy(client::authenticate)
            .isInstanceOf(OdooException.class)
            .hasMessageContaining("authentication");
    }

    @Test
    void executeKwSendsDbUidPasswordModelMethodArgsAndKwargs() {
        expectAuthenticateReturning("6");
        odoo.expect(requestTo(ODOO + "/jsonrpc"))
            .andExpect(jsonPath("$.params.service").value("object"))
            .andExpect(jsonPath("$.params.method").value("execute_kw"))
            .andExpect(jsonPath("$.params.args[0]").value("printflow"))
            .andExpect(jsonPath("$.params.args[1]").value(6))
            .andExpect(jsonPath("$.params.args[2]").value("pw"))
            .andExpect(jsonPath("$.params.args[3]").value("res.partner"))
            .andExpect(jsonPath("$.params.args[4]").value("search_count"))
            .andExpect(jsonPath("$.params.args[5][0][0][0]").value("ref"))
            .andExpect(jsonPath("$.params.args[6].limit").value(1))
            .andRespond(withSuccess(result("3"), MediaType.APPLICATION_JSON));

        Object count = client.executeKw("res.partner", "search_count",
                List.of(List.of(List.of("ref", "=", "C-DEMO"))), Map.of("limit", 1));

        assertThat(count).isEqualTo(3);
        odoo.verify();
    }

    @Test
    void theUidIsReusedAuthenticateIsCalledOnlyOnce() {
        expectAuthenticateReturning("6");
        odoo.expect(twice(), requestTo(ODOO + "/jsonrpc"))
            .andExpect(jsonPath("$.params.method").value("execute_kw"))
            .andRespond(withSuccess(result("0"), MediaType.APPLICATION_JSON));

        client.executeKw("res.partner", "search_count", List.of(List.of()), Map.of());
        client.executeKw("res.partner", "search_count", List.of(List.of()), Map.of());

        odoo.verify();
    }

    @Test
    void anOdooErrorBecomesAnOdooExceptionCarryingOdoosMessage() {
        expectAuthenticateReturning("6");
        odoo.expect(requestTo(ODOO + "/jsonrpc"))
            .andRespond(withSuccess("""
                {"jsonrpc":"2.0","id":null,"error":{"code":200,"message":"Odoo Server Error",
                 "data":{"name":"odoo.exceptions.AccessError",
                         "message":"You are not allowed to create 'Product Variant' (product.product) records."}}}
                """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.executeKw("product.product", "create", List.of(Map.of("name", "x")), Map.of()))
            .isInstanceOf(OdooException.class)
            .hasMessageContaining("not allowed to create");
    }

    @Test
    void afterAFailureTheNextCallLogsInAgain() {
        // Odoo base recreated by init.sh: the remembered uid now points to nothing (answer measured on Odoo 17).
        expectAuthenticateReturning("6");
        odoo.expect(requestTo(ODOO + "/jsonrpc"))
            .andExpect(jsonPath("$.params.args[1]").value(6))
            .andRespond(withSuccess("""
                {"jsonrpc":"2.0","id":null,"error":{"code":200,"message":"Odoo Server Error",
                 "data":{"name":"odoo.exceptions.MissingError","message":"Record does not exist or has been deleted."}}}
                """, MediaType.APPLICATION_JSON));
        expectAuthenticateReturning("7");
        odoo.expect(requestTo(ODOO + "/jsonrpc"))
            .andExpect(jsonPath("$.params.args[1]").value(7))
            .andRespond(withSuccess(result("0"), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.executeKw("res.partner", "search_count", List.of(List.of()), Map.of()))
            .isInstanceOf(OdooException.class);
        assertThat(client.executeKw("res.partner", "search_count", List.of(List.of()), Map.of())).isEqualTo(0);
        odoo.verify();
    }
}
