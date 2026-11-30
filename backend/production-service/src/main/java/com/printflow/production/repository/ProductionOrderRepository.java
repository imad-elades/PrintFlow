package com.printflow.production.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.production.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface ProductionOrderRepository extends JpaRepository<ProductionOrder, UUID>, JpaSpecificationExecutor<ProductionOrder> {
    Optional<ProductionOrder> findByOrderId(UUID orderId);
    @Query("select p.status, count(p) from ProductionOrder p group by p.status") List<Object[]> countByStatus();
    @Query("select p from ProductionOrder p where p.dueDate < :today and p.status not in (com.printflow.production.domain.ProductionStatus.COMPLETED, com.printflow.production.domain.ProductionStatus.CANCELLED)") List<ProductionOrder> findLate(java.time.LocalDate today);
}
