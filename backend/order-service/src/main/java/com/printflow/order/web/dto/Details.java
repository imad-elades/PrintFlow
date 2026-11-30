package com.printflow.order.web.dto;

import java.util.List;

public final class Details {
    private Details() {}
    public record QuoteDetail(QuoteDto quote, List<QuoteLineDto> lines) {}
    public record OrderDetail(SalesOrderDto order, List<OrderItemDto> items, List<OrderStatusHistoryDto> history, boolean productionLinked) {}
}
