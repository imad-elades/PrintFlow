package com.printflow.inventory.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.inventory.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface MaterialRepository extends JpaRepository<Material, UUID>, JpaSpecificationExecutor<Material> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) @Query("select m from Material m where m.id = :id") Optional<Material> findByIdForUpdate(UUID id);
    Optional<Material> findByBarcode(String barcode);
    Optional<Material> findBySku(String sku);
    /** Low stock computed by the database (available = onHand - reserved <= minThreshold), not by loading every material. */
    @Query("select m from Material m where m.active = true and (m.onHand - m.reserved) <= m.minThreshold order by m.name") java.util.List<Material> findLowStock();
    Optional<Material> findByBarcodeIgnoreCase(String barcode);
    Optional<Material> findBySkuIgnoreCase(String sku);
}
