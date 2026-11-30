package com.printflow.production.web.dto;

import java.util.List;

public final class Details {
    private Details() {}
    public record ProductionOrderDetail(ProductionOrderDto order, List<ProductionOperationDto> operations, List<MaterialRequirementDto> requirements) {}
    public record Stats(java.util.Map<String, Long> byStatus, long late) {}
}
