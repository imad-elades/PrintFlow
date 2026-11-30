package com.printflow.catalog.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.catalog.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, UUID>, JpaSpecificationExecutor<ProductVariant> {
    List<ProductVariant> findByProductId(UUID productId);
}
