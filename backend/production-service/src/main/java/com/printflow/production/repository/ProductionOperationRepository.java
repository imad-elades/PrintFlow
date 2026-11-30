package com.printflow.production.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.production.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface ProductionOperationRepository extends JpaRepository<ProductionOperation, UUID>, JpaSpecificationExecutor<ProductionOperation> {
    List<ProductionOperation> findByProductionOrderIdOrderBySequenceAsc(UUID productionOrderId);
    List<ProductionOperation> findByAssignedToAndStatusIn(String assignedTo, java.util.Collection<OperationStatus> statuses);
}
