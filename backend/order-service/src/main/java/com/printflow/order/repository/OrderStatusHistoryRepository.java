package com.printflow.order.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.order.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface OrderStatusHistoryRepository extends JpaRepository<OrderStatusHistory, UUID>, JpaSpecificationExecutor<OrderStatusHistory> {
    List<OrderStatusHistory> findByOrderIdOrderByChangedAtAsc(UUID orderId);
}
