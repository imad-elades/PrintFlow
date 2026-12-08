package com.printflow.odooconnector.printflow;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * The only way the connector talks to PrintFlow: authenticated GET requests (CADRAGE P3, read-only).
 * Every failure becomes a {@link PrintFlowException} that says what to do.
 */
final class PrintFlowHttp {

    private final PrintFlowTokenSource tokens;
    private final RestClient http;

    PrintFlowHttp(PrintFlowTokenSource tokens, RestClient.Builder builder) {
        this.tokens = tokens;
        this.http = builder.build();
    }

    <T> T get(String url, ParameterizedTypeReference<T> type) {
        try {
            return http.get().uri(url)
                    .header("Authorization", "Bearer " + tokens.token())
                    .retrieve()
                    .body(type);
        } catch (RestClientResponseException e) {
            throw new PrintFlowException(explain(e.getStatusCode(), url), e);
        } catch (RestClientException e) {
            throw new PrintFlowException("PrintFlow unreachable: GET " + url + " (" + e.getMessage() + ")", e);
        }
    }

    private static String explain(HttpStatusCode status, String url) {
        if (status.value() == 401 || status.value() == 403) {
            return "PrintFlow refused GET " + url + " (HTTP " + status.value() + "): the connector account has no read access"
                    + " on this API. See documentation/odoo/CADRAGE.md §7 Q3 (PRINTFLOW_AUTH_MODE).";
        }
        return "PrintFlow answered HTTP " + status.value() + " to GET " + url;
    }
}
