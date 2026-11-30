package com.printflow.iotquality.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.iotquality.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface QualityInspectionRepository extends JpaRepository<QualityInspection, UUID>, JpaSpecificationExecutor<QualityInspection> {
}
