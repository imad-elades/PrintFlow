package com.printflow.odooconnector.printflow;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

class KeycloakTokenSourceTest {

    private static final String TOKEN_URI = "http://kc.test/realms/PRINTFLOW/protocol/openid-connect/token";
    private static final Clock NOW = Clock.fixed(Instant.parse("2026-12-07T22:00:00Z"), ZoneOffset.UTC);

    private static PrintFlowProperties props(String mode) {
        return new PrintFlowProperties(new PrintFlowProperties.Services("o", "c", "k", "i"),
                new PrintFlowProperties.Auth(mode, TOKEN_URI, null, "svc-secret", "odoo-bot", "bot-pw"));
    }

    private static LinkedMultiValueMap<String, String> form(Map<String, String> values) {
        var form = new LinkedMultiValueMap<String, String>();
        values.forEach(form::add);
        return form;
    }

    @Test
    void botUserUsesThePasswordGrantOnPrintflowCliAndCachesTheToken() {
        RestClient.Builder builder = RestClient.builder();
        var keycloak = MockRestServiceServer.bindTo(builder).build();
        keycloak.expect(once(), requestTo(TOKEN_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().formDataContains(Map.of("grant_type", "password", "client_id", "printflow-cli",
                        "username", "odoo-bot", "password", "bot-pw")))
                .andRespond(withSuccess("{\"access_token\":\"T1\",\"expires_in\":300}", MediaType.APPLICATION_JSON));

        var source = new KeycloakTokenSource(props("bot-user"), builder, NOW);

        assertThat(source.token()).isEqualTo("T1");
        assertThat(source.token()).isEqualTo("T1");   // cached: Keycloak called once
        keycloak.verify();
    }

    @Test
    void serviceAccountUsesClientCredentialsOnPrintflowServices() {
        RestClient.Builder builder = RestClient.builder();
        var keycloak = MockRestServiceServer.bindTo(builder).build();
        keycloak.expect(requestTo(TOKEN_URI))
                .andExpect(content().formData(form(Map.of("client_id", "printflow-services",
                        "grant_type", "client_credentials", "client_secret", "svc-secret"))))
                .andRespond(withSuccess("{\"access_token\":\"S1\",\"expires_in\":300}", MediaType.APPLICATION_JSON));

        assertThat(new KeycloakTokenSource(props("service-account"), builder, NOW).token()).isEqualTo("S1");
    }

    @Test
    void refusedLoginIsAPrintFlowException() {
        RestClient.Builder builder = RestClient.builder();
        var keycloak = MockRestServiceServer.bindTo(builder).build();
        keycloak.expect(requestTo(TOKEN_URI)).andRespond(withUnauthorizedRequest());

        assertThatThrownBy(() -> new KeycloakTokenSource(props("bot-user"), builder, NOW).token())
                .isInstanceOf(PrintFlowException.class)
                .hasMessageContaining("mode=bot-user");
    }

    @Test
    void enabledWithoutBotPasswordRefusesToStart() {
        var auth = new PrintFlowProperties.Auth("bot-user", TOKEN_URI, null, null, "odoo-bot", "");
        assertThatThrownBy(auth::validate).isInstanceOf(IllegalStateException.class).hasMessageContaining("ODOO_BOT_PASSWORD");
        assertThat(auth.toString()).doesNotContain("bot-pw");
    }
}
