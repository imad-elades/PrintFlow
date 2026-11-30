package com.printflow.order.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.order.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, UUID>, JpaSpecificationExecutor<SalesOrder> {
    Page<SalesOrder> findByCustomerId(UUID customerId, Pageable p);
    @Query("select s.status, count(s) from SalesOrder s group by s.status") List<Object[]> countByStatus();
}
