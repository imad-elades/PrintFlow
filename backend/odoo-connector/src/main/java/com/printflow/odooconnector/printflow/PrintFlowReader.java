package com.printflow.odooconnector.printflow;

import com.printflow.odooconnector.printflow.PrintFlowModel.Address;
import com.printflow.odooconnector.printflow.PrintFlowModel.Customer;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderDetail;
import com.printflow.odooconnector.printflow.PrintFlowModel.OrderSummary;
import com.printflow.odooconnector.printflow.PrintFlowModel.Page;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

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
    private static final ParameterizedTypeReference<Page<Address>> ADDRESS_PAGE = new ParameterizedTypeReference<>() {};

    private final PrintFlowProperties.Services services;
    private final PrintFlowHttp http;

    public PrintFlowReader(PrintFlowProperties props, PrintFlowTokenSource tokens, RestClient.Builder builder) {
        this.services = props.services();
        this.http = new PrintFlowHttp(tokens, builder);
    }

    /** Every DELIVERED order, oldest first, all pages. These are the orders to invoice (CADRAGE flow F1). */
    public List<OrderSummary> deliveredOrders() {
        List<OrderSummary> all = new ArrayList<>();
        int page = 0;
        int totalPages;
        do {
            String url = services.order() + "/api/orders?status=DELIVERED&sort=createdAt,asc&size=" + PAGE_SIZE + "&page=" + page;
            Page<OrderSummary> p = http.get(url, ORDER_PAGE);
            if (p == null || p.content() == null) break;
            all.addAll(p.content());
            totalPages = p.page() == null ? 1 : p.page().totalPages();
            page++;
        } while (page < totalPages);
        return all;
    }

    /** Header + lines of one order (needed for a detailed, legal invoice). */
    public OrderDetail order(UUID orderId) {
        return http.get(services.order() + "/api/orders/" + orderId, ParameterizedTypeReference.forType(OrderDetail.class));
    }

    /** Customer master data owned by PrintFlow (name, e-mail, ICE) and its billing address (printed on the invoice). */
    public Customer customer(UUID customerId) {
        Customer c = http.get(services.customer() + "/api/customers/" + customerId, ParameterizedTypeReference.forType(Customer.class));
        return c == null ? null : c.withBillingAddress(billingAddress(customerId));
    }

    /** The address PrintFlow flags as billing, else the customer's most recent one, else null. */
    Address billingAddress(UUID customerId) {
        Page<Address> p = http.get(services.customer() + "/api/addresses?customerId=" + customerId + "&size=50", ADDRESS_PAGE);
        if (p == null || p.content() == null || p.content().isEmpty()) return null;
        return p.content().stream().filter(a -> Boolean.TRUE.equals(a.billing())).findFirst().orElse(p.content().get(0));
    }
}
