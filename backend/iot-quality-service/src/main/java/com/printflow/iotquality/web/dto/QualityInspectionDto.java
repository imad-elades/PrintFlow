package com.printflow.iotquality.web.dto;

import java.time.Instant;
import java.util.UUID;
import com.printflow.iotquality.domain.*;
import jakarta.validation.constraints.*;

public record QualityInspectionDto(UUID id, UUID productionOrderId, UUID orderId, UUID operationId, String inspector, Integer inspectedQuantity, Integer defectQuantity, InspectionResult result, String comments, Instant inspectedAt, Instant createdAt, Instant updatedAt) {
    public static QualityInspectionDto from(QualityInspection e) { return new QualityInspectionDto(e.getId(), e.getProductionOrderId(), e.getOrderId(), e.getOperationId(), e.getInspector(), e.getInspectedQuantity(), e.getDefectQuantity(), e.getResult(), e.getComments(), e.getInspectedAt(), e.getCreatedAt(), e.getUpdatedAt()); }
}
