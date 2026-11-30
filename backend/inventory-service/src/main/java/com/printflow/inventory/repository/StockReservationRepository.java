package com.printflow.inventory.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.inventory.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface StockReservationRepository extends JpaRepository<StockReservation, UUID>, JpaSpecificationExecutor<StockReservation> {
    List<StockReservation> findByProductionOrderId(UUID productionOrderId);
}
