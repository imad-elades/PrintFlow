package com.printflow.production.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.production.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface WorkstationRepository extends JpaRepository<Workstation, UUID>, JpaSpecificationExecutor<Workstation> {
}
