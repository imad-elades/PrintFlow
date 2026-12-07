package com.printflow.iotquality.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.iotquality.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface QualityInspectionRepository extends JpaRepository<QualityInspection, UUID>, JpaSpecificationExecutor<QualityInspection> {
    @Query("select coalesce(sum(q.inspectedQuantity), 0) from QualityInspection q") long totalInspected();
    @Query("select coalesce(sum(q.defectQuantity), 0) from QualityInspection q") long totalDefects();
}
