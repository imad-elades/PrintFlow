package com.printflow.inventory.web.dto;

import com.printflow.inventory.domain.MovementType;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public final class Requests {
    private Requests() {}
    /** quantity is positive for RECEIPT / ISSUE / CONSUMPTION and signed (non zero) for ADJUSTMENT. */
    public record Movement(@NotNull UUID materialId, @NotNull MovementType type, @NotNull BigDecimal quantity, String reason, String reference) {}
    public record Reserve(@NotNull UUID materialId, @NotNull UUID productionOrderId, @NotNull @Positive BigDecimal quantity, Boolean allowPartial) {}
    public record StockView(UUID materialId, String sku, String name, String unit, BigDecimal onHand, BigDecimal reserved,
                            BigDecimal available, BigDecimal minThreshold, boolean low) {}
}
