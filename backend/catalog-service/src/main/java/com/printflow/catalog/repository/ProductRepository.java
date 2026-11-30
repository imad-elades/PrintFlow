package com.printflow.catalog.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.catalog.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface ProductRepository extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product> {
}
