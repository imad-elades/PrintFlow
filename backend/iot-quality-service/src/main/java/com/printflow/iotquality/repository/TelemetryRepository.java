package com.printflow.iotquality.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.iotquality.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface TelemetryRepository extends JpaRepository<Telemetry, UUID>, JpaSpecificationExecutor<Telemetry> {
    long deleteByRecordedAtBefore(Instant cutoff);
    Optional<Telemetry> findFirstByMachineIdOrderByRecordedAtDesc(UUID machineId);
}
