package com.printflow.order.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.order.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface OrderItemRepository extends JpaRepository<OrderItem, UUID>, JpaSpecificationExecutor<OrderItem> {
    List<OrderItem> findByOrderId(UUID orderId);
}
