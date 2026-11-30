package com.printflow.customer.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.customer.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface CustomerRepository extends JpaRepository<Customer, UUID>, JpaSpecificationExecutor<Customer> {
    Optional<Customer> findFirstByEmailIgnoreCase(String email);
}
