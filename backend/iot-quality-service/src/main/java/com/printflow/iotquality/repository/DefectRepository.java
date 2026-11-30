package com.printflow.iotquality.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.iotquality.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface DefectRepository extends JpaRepository<Defect, UUID>, JpaSpecificationExecutor<Defect> {
    @Query("select d.defectType as type, sum(d.quantity) as qty from Defect d group by d.defectType order by sum(d.quantity) desc")
    java.util.List<Object[]> pareto();
}
