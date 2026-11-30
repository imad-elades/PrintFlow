package com.printflow.iotquality.service;

import com.printflow.iotquality.domain.*;
import com.printflow.iotquality.remote.OrderClient;
import com.printflow.iotquality.repository.*;
import com.printflow.iotquality.security.CurrentUser;
import com.printflow.iotquality.web.dto.*;
import com.printflow.iotquality.web.dto.Requests.*;
import com.printflow.iotquality.web.error.*;
import java.time.Instant;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class QualityService {
    private static final Logger log = LoggerFactory.getLogger(QualityService.class);
    private final QualityInspectionRepository inspections;
    private final DefectRepository defects;
    private final MachineRepository machines;
    private final MaintenanceOrderRepository maintenance;
    private final OrderClient orders;
    private final TransactionTemplate tx;

    public QualityService(QualityInspectionRepository inspections, DefectRepository defects, MachineRepository machines,
                          MaintenanceOrderRepository maintenance, OrderClient orders, TransactionTemplate tx) {
        this.inspections = inspections; this.defects = defects; this.machines = machines; this.maintenance = maintenance; this.orders = orders; this.tx = tx;
    }

    public InspectionOutcome inspect(Inspection in) {
        if (in.defectQuantity() > in.inspectedQuantity()) throw new BadRequestException("Defects (" + in.defectQuantity() + ") exceed inspected quantity (" + in.inspectedQuantity() + ")");
        if (in.result() == InspectionResult.PENDING) throw new BadRequestException("An inspection result must be PASSED, FAILED or REWORK_REQUIRED");
        if (in.result() == InspectionResult.PASSED && in.defectQuantity() > 0 && in.defects() == null)
            log.info("PASSED inspection with {} defects and no defect detail", in.defectQuantity());
        QualityInspection saved = tx.execute(st -> {
            QualityInspection q = new QualityInspection();
            q.setProductionOrderId(in.productionOrderId()); q.setOrderId(in.orderId()); q.setOperationId(in.operationId());
            q.setInspector(CurrentUser.username()); q.setInspectedQuantity(in.inspectedQuantity()); q.setDefectQuantity(in.defectQuantity());
            q.setResult(in.result()); q.setComments(in.comments()); q.setInspectedAt(Instant.now());
            q = inspections.save(q);
            if (in.defects() != null) for (DefectIn d : in.defects()) {
                Defect x = new Defect();
                x.setInspectionId(q.getId()); x.setDefectType(d.defectType()); x.setQuantity(d.quantity()); x.setDescription(d.description());
                defects.save(x);
            }
            return q;
        });
        // RG08: the order only becomes READY after a PASSED quality validation; rework sends it back to production
        boolean updated = false;
        if (in.orderId() != null && in.result() != InspectionResult.FAILED) {
            try {
                orders.transition(in.orderId(), in.result() == InspectionResult.PASSED ? "READY" : "IN_PRODUCTION",
                    "Quality inspection " + saved.getId() + ": " + in.result());
                updated = true;
            } catch (RuntimeException e) {
                log.warn("Order {} not updated after inspection {}: {}", in.orderId(), saved.getId(), e.getMessage());
            }
        }
        return new InspectionOutcome(QualityInspectionDto.from(saved), updated);
    }

    public Kpis kpis() {
        long inspected = 0, defect = 0;
        for (QualityInspection q : inspections.findAll()) { inspected += q.getInspectedQuantity(); defect += q.getDefectQuantity(); }
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (MachineStatus s : MachineStatus.values()) byStatus.put(s.name(), 0L);
        for (Machine m : machines.findAll()) byStatus.merge(m.getStatus().name(), 1L, Long::sum);
        double rej = inspected == 0 ? 0 : (double) defect / inspected;
        long open = maintenance.findAll().stream().filter(m -> m.getStatus() == MaintenanceStatus.OPEN || m.getStatus() == MaintenanceStatus.IN_PROGRESS).count();
        return new Kpis(inspected, defect, inspected == 0 ? 1.0 : 1 - rej, rej, byStatus, open);
    }
}
