package com.printflow.odooconnector.printflow;

import com.printflow.odooconnector.printflow.PrintFlowModel.Customer;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderDetail;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderSummary;
import com.printflow.odooconnector.printflow.PrintFlowModel.Page;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Read-only access to PrintFlow (CADRAGE P3): only GET requests on the existing APIs, nothing is ever written.
 */
@Component
public class PrintFlowReader {

    static final int PAGE_SIZE = 50;
    private static final ParameterizedTypeReference<Page<OrderSummary>> ORDER_PAGE = new ParameterizedTypeReference<>() {};

    private final PrintFlowProperties.Services services;
    private final PrintFlowTokenSource tokens;
    private final RestClient http;

    public PrintFlowReader(PrintFlowProperties props, PrintFlowTokenSource tokens, RestClient.Builder builder) {
        this.services = props.services();
        this.tokens = tokens;
        this.http = builder.build();
    }

    /** Every DELIVERED order, oldest first, all pages. These are the orders to invoice (CADRAGE flow F1). */
    public List<OrderSummary> deliveredOrders() {
        List<OrderSummary> all = new ArrayList<>();
        int page = 0;
        int totalPages;
        do {
            String url = services.order() + "/api/orders?status=DELIVERED&sort=createdAt,asc&size=" + PAGE_SIZE + "&page=" + page;
            Page<OrderSummary> p = get(url, ORDER_PAGE);
            if (p == null || p.content() == null) break;
            all.addAll(p.content());
            totalPages = p.page() == null ? 1 : p.page().totalPages();
            page++;
        } while (page < totalPages);
        return all;
    }

    /** Header + lines of one order (needed for a detailed, legal invoice). */
    public OrderDetail order(UUID orderId) {
        return get(services.order() + "/api/orders/" + orderId, ParameterizedTypeReference.forType(OrderDetail.class));
    }

    /** Customer master data owned by PrintFlow (name, e-mail, ICE). */
    public Customer customer(UUID customerId) {
        return get(services.customer() + "/api/customers/" + customerId, ParameterizedTypeReference.forType(Customer.class));
    }

    private <T> T get(String url, ParameterizedTypeReference<T> type) {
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
