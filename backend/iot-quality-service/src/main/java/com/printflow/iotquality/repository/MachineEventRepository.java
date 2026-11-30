package com.printflow.iotquality.repository;

import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import com.printflow.iotquality.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

public interface MachineEventRepository extends JpaRepository<MachineEvent, UUID>, JpaSpecificationExecutor<MachineEvent> {
    Optional<MachineEvent> findFirstByMachineIdAndTypeOrderByOccurredAtDesc(UUID machineId, EventType type);
    long deleteByOccurredAtBefore(Instant cutoff);
}
