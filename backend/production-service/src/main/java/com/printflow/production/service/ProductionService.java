package com.printflow.production.service;

import com.printflow.production.domain.*;
import com.printflow.production.remote.RemoteServices;
import com.printflow.production.repository.*;
import com.printflow.production.security.CurrentUser;
import com.printflow.production.web.dto.*;
import com.printflow.production.web.dto.Details.*;
import com.printflow.production.web.dto.Requests.*;
import com.printflow.production.web.error.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ProductionService {
    private static final Logger log = LoggerFactory.getLogger(ProductionService.class);
    /** Standard textile flow of the MVP (guide 0.1): preparation -> print -> dry/finish -> control -> packing. */
    static final List<String> FLOW = List.of("PREPARATION", "IMPRESSION", "SECHAGE_FINITION", "CONTROLE", "EMBALLAGE");

    private final ProductionOrderRepository pos;
    private final ProductionOperationRepository ops;
    private final MaterialRequirementRepository reqs;
    private final WorkstationRepository stations;
    private final RemoteServices remote;
    private final TransactionTemplate tx;
    private final com.printflow.production.platform.outbox.OutboxService outbox;

    public ProductionService(ProductionOrderRepository pos, ProductionOperationRepository ops, MaterialRequirementRepository reqs,
                             WorkstationRepository stations, RemoteServices remote, TransactionTemplate tx,
                             com.printflow.production.platform.outbox.OutboxService outbox) {
        this.pos = pos; this.ops = ops; this.reqs = reqs; this.stations = stations; this.remote = remote; this.tx = tx; this.outbox = outbox;
    }

    private static String json(String to, String comment) {
        return "{\"to\":\"" + to + "\",\"comment\":\"" + comment.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
    }

    private void kick() { try { outbox.relayOnce(); } catch (RuntimeException e) { log.debug("Immediate outbox relay failed, scheduler will retry: {}", e.getMessage()); } }

    // ------------------------------------------------------------------ create (idempotent on orderId)
    public record Created(ProductionOrderDetail detail, boolean created) {}

    public Created create(CreateProductionOrder req) {
        Optional<ProductionOrder> existing = pos.findByOrderId(req.orderId());
        if (existing.isPresent()) return new Created(detail(existing.get()), false);   // idempotence: no duplicate on retry
        try {
            return tx.execute(st -> {
                ProductionOrder po = new ProductionOrder();
                po.setReference("OF-" + LocalDate.now().getYear() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
                po.setOrderId(req.orderId()); po.setOrderNumber(req.orderNumber()); po.setPlannedQuantity(req.plannedQuantity());
                po.setDueDate(req.dueDate()); po.setNotes(req.notes());
                po = pos.saveAndFlush(po);
                int seq = 1;
                for (String name : FLOW) {
                    ProductionOperation op = new ProductionOperation();
                    op.setProductionOrderId(po.getId()); op.setSequence(seq); op.setName(name);
                    op.setStatus(seq == 1 ? OperationStatus.READY : OperationStatus.PENDING);
                    op.setPlannedQuantity(req.plannedQuantity());
                    ops.save(op);
                    seq++;
                }
                return new Created(detail(po), true);
            });
        } catch (org.springframework.dao.DataIntegrityViolationException race) {
            return new Created(detail(pos.findByOrderId(req.orderId()).orElseThrow()), false);
        }
    }

    // ------------------------------------------------------------------ reads
    public ProductionOrderDetail get(UUID id) { return detail(find(id)); }

    public Page<ProductionOrderDto> list(ProductionStatus status, Pageable p) {
        Specification<ProductionOrder> s = (r, q, cb) -> cb.conjunction();
        if (status != null) s = s.and((r, q, cb) -> cb.equal(r.get("status"), status));
        return pos.findAll(s, p).map(ProductionOrderDto::from);
    }

    public List<ProductionOrderDto> late() { return pos.findLate(LocalDate.now()).stream().map(ProductionOrderDto::from).toList(); }

    public Stats stats() {
        Map<String, Long> m = new LinkedHashMap<>();
        for (ProductionStatus s : ProductionStatus.values()) m.put(s.name(), 0L);
        for (Object[] r : pos.countByStatus()) m.put(r[0].toString(), (Long) r[1]);
        return new Stats(m, pos.findLate(LocalDate.now()).size());
    }

    // ------------------------------------------------------------------ requirements / release
    public ProductionOrderDetail setRequirements(UUID id, Requirements r) {
        return tx.execute(st -> {
            ProductionOrder po = find(id);
            if (po.getStatus() != ProductionStatus.PLANNED) throw new ConflictException("Requirements can only change while PLANNED (is " + po.getStatus() + ")");
            reqs.deleteAll(reqs.findByProductionOrderId(id));
            reqs.flush();
            for (Requirement x : r.items()) {
                MaterialRequirement m = new MaterialRequirement();
                m.setProductionOrderId(id); m.setMaterialId(x.materialId()); m.setQuantity(x.quantity());
                reqs.save(m);
            }
            return detail(po);
        });
    }

    /** Release = verify and reserve raw material in inventory-service (all or nothing). */
    public ProductionOrderDetail release(UUID id) {
        ProductionOrder po = find(id);
        if (po.getStatus() != ProductionStatus.PLANNED) throw new ConflictException("Only a PLANNED production order can be released (is " + po.getStatus() + ")");
        List<MaterialRequirement> todo = reqs.findByProductionOrderId(id).stream().filter(m -> m.getReservationId() == null).toList();
        List<UUID> done = new ArrayList<>();
        try {
            for (MaterialRequirement m : todo) {
                RemoteServices.ReservationView r = remote.reserve(new RemoteServices.ReservationRequest(m.getMaterialId(), id, m.getQuantity()));
                done.add(r.id());
                m.setReservationId(r.id());
                reqs.save(m);
            }
        } catch (RuntimeException e) {
            for (UUID rid : done) { try { remote.releaseReservation(rid); } catch (RuntimeException x) { log.error("Could not roll back reservation {}", rid, x); } }
            for (MaterialRequirement m : todo) { m.setReservationId(null); reqs.save(m); }
            if (e instanceof ConflictException) throw new ConflictException("Stock is insufficient, production order not released: " + e.getMessage());
            throw e;
        }
        return tx.execute(st -> { ProductionOrder x = find(id); x.setStatus(ProductionStatus.RELEASED); pos.save(x); return detail(x); });
    }

    // ------------------------------------------------------------------ order-level lifecycle
    public ProductionOrderDetail start(UUID id) {
        ProductionOrder po = tx.execute(st -> {
            ProductionOrder x = find(id);
            if (x.getStatus() != ProductionStatus.RELEASED) throw new ConflictException("Only a RELEASED production order can start (is " + x.getStatus() + ")");
            x.setStatus(ProductionStatus.IN_PROGRESS); x.setStartedAt(Instant.now());
            enqueueTransition(x, "IN_PRODUCTION", "Production " + x.getReference() + " started");
            return pos.save(x);
        });
        kick();
        return detail(po);
    }

    public ProductionOrderDetail pause(UUID id) { return move(id, ProductionStatus.IN_PROGRESS, ProductionStatus.PAUSED); }
    public ProductionOrderDetail resume(UUID id) { return move(id, ProductionStatus.PAUSED, ProductionStatus.IN_PROGRESS); }

    private ProductionOrderDetail move(UUID id, ProductionStatus from, ProductionStatus to) {
        return tx.execute(st -> {
            ProductionOrder x = find(id);
            if (x.getStatus() != from) throw new ConflictException("Expected " + from + " but production order is " + x.getStatus());
            x.setStatus(to);
            return detail(pos.save(x));
        });
    }

    public ProductionOrderDetail cancel(UUID id) {
        ProductionOrder po = find(id);
        if (EnumSet.of(ProductionStatus.IN_PROGRESS, ProductionStatus.COMPLETED, ProductionStatus.CANCELLED).contains(po.getStatus()))
            throw new ConflictException("Cannot cancel a " + po.getStatus() + " production order");
        ProductionOrderDetail out = tx.execute(st -> {
            ProductionOrder x = find(id); x.setStatus(ProductionStatus.CANCELLED);
            for (MaterialRequirement m : reqs.findByProductionOrderId(id))
                if (m.getReservationId() != null) outbox.enqueue("RELEASE_RESERVATION", m.getReservationId(), null, "RR:" + m.getReservationId());
            return detail(pos.save(x));
        });
        kick();
        return out;
    }

    // ------------------------------------------------------------------ operations
    public ProductionOperationDto operation(UUID opId) {
        ProductionOperation op = findOp(opId);
        return toDto(op, ops.findByProductionOrderIdOrderBySequenceAsc(op.getProductionOrderId()));
    }

    public List<ProductionOperationDto> operations(UUID productionOrderId, String assignedTo) {
        if (productionOrderId != null) {
            List<ProductionOperation> orderOps = ops.findByProductionOrderIdOrderBySequenceAsc(productionOrderId);
            return orderOps.stream().map(op -> toDto(op, orderOps)).toList();
        }
        if (assignedTo != null) {
            List<ProductionOperation> mine = ops.findByAssignedToAndStatusIn(assignedTo, EnumSet.of(OperationStatus.READY, OperationStatus.RUNNING));
            java.util.Map<UUID, List<ProductionOperation>> byOrder = new java.util.HashMap<>();
            return mine.stream().map(op -> toDto(op, byOrder.computeIfAbsent(op.getProductionOrderId(), ops::findByProductionOrderIdOrderBySequenceAsc))).toList();
        }
        throw new BadRequestException("productionOrderId or assignedTo is required");
    }

    public List<ProductionOperationDto> myTasks() { return operations(null, CurrentUser.username()); }

    public ProductionOperationDto assign(UUID opId, Assign a) {
        return tx.execute(st -> {
            ProductionOperation op = findOp(opId);
            if (op.getStatus() == OperationStatus.COMPLETED) throw new ConflictException("Operation already completed");
            if (a.workstationId() != null && !stations.existsById(a.workstationId())) throw new NotFoundException("Workstation " + a.workstationId() + " not found");
            op.setAssignedTo(a.assignedTo()); op.setWorkstationId(a.workstationId());
            return ProductionOperationDto.from(ops.save(op));
        });
    }

    public ProductionOperationDto startOperation(UUID opId) {
        return tx.execute(st -> {
            ProductionOperation op = findOp(opId);
            checkOperatorRight(op);                                    // RG09
            ProductionOrder po = find(op.getProductionOrderId());
            if (po.getStatus() != ProductionStatus.IN_PROGRESS) throw new ConflictException("Production order is " + po.getStatus() + ", not IN_PROGRESS");
            if (op.getStatus() != OperationStatus.READY) throw new ConflictException("Operation is " + op.getStatus() + ", not READY");
            op.setStatus(OperationStatus.RUNNING); op.setStartedAt(Instant.now());
            return ProductionOperationDto.from(ops.save(op));
        });
    }

    public ProductionOperationDto completeOperation(UUID opId, Complete c) {
        // RG07: good + rejected == completed. (RG06: a positive completed quantity is mandatory, validated on the DTO.)
        if (c.goodQuantity() + c.rejectedQuantity() != c.completedQuantity())
            throw new BadRequestException("RG07: good (" + c.goodQuantity() + ") + rejected (" + c.rejectedQuantity() + ") must equal completed (" + c.completedQuantity() + ")");
        final ProductionOrder[] finished = {null};
        ProductionOperationDto dto = tx.execute(st -> {
            ProductionOperation op = findOp(opId);
            checkOperatorRight(op);
            if (op.getStatus() != OperationStatus.RUNNING) throw new ConflictException("Operation is " + op.getStatus() + ", not RUNNING");
            // RG11 (flow conservation): an operation cannot finish more pieces than the previous one delivered as good (first operation: planned quantity).
            int available = availableQuantityFor(op, ops.findByProductionOrderIdOrderBySequenceAsc(op.getProductionOrderId()));
            if (c.completedQuantity() > available)
                throw new ConflictException("RG11: " + c.completedQuantity() + " pieces declared but only " + available + " are available from the previous operation");
            op.setStatus(OperationStatus.COMPLETED); op.setCompletedAt(Instant.now());
            op.setCompletedQuantity(c.completedQuantity()); op.setGoodQuantity(c.goodQuantity()); op.setRejectedQuantity(c.rejectedQuantity());
            ops.save(op);
            List<ProductionOperation> all = ops.findByProductionOrderIdOrderBySequenceAsc(op.getProductionOrderId());
            Optional<ProductionOperation> next = all.stream().filter(o -> o.getSequence() > op.getSequence()).findFirst();
            if (next.isPresent()) {
                next.get().setStatus(OperationStatus.READY);
                ops.save(next.get());
            } else {
                ProductionOrder po = find(op.getProductionOrderId());
                po.setStatus(ProductionStatus.COMPLETED); po.setCompletedAt(Instant.now());
                po.setProducedQuantity(c.completedQuantity()); po.setGoodQuantity(c.goodQuantity());
                po.setRejectedQuantity(all.stream().mapToInt(ProductionOperation::getRejectedQuantity).sum());
                finished[0] = pos.save(po);
                for (MaterialRequirement m : reqs.findByProductionOrderId(po.getId()))
                    if (m.getReservationId() != null) outbox.enqueue("CONSUME_RESERVATION", m.getReservationId(), null, "CR:" + m.getReservationId());
                enqueueTransition(po, "QUALITY_CHECK", "Production " + po.getReference() + " completed");
            }
            return ProductionOperationDto.from(op);
        });
        if (finished[0] != null) kick();
        return dto;
    }

    /** Written in the same DB transaction as the production change; delivered (and retried) by the outbox relay. */
    private void enqueueTransition(ProductionOrder po, String status, String comment) {
        outbox.enqueue("ORDER_TRANSITION", po.getOrderId(), json(status, comment), "OT:" + po.getId() + ":" + status);
    }

    /** RG09: a plain operator only works on operations assigned to them. */
    private void checkOperatorRight(ProductionOperation op) {
        if (CurrentUser.hasAnyRole("ADMIN", "PRODUCTION_MANAGER")) return;
        if (!CurrentUser.hasAnyRole("OPERATOR")) throw new AccessDeniedException("Role not allowed");
        if (!CurrentUser.username().equals(op.getAssignedTo())) throw new AccessDeniedException("RG09: operation not assigned to you");
    }

    private ProductionOrder find(UUID id) { return pos.findById(id).orElseThrow(() -> new NotFoundException("ProductionOrder " + id + " not found")); }
    private ProductionOperation findOp(UUID id) { return ops.findById(id).orElseThrow(() -> new NotFoundException("Operation " + id + " not found")); }

    private int availableQuantityFor(ProductionOperation op, List<ProductionOperation> orderOps) {
        return orderOps.stream().filter(o -> o.getSequence() < op.getSequence()).reduce((a, b) -> b)
            .map(ProductionOperation::getGoodQuantity).orElse(op.getPlannedQuantity());
    }

    private ProductionOperationDto toDto(ProductionOperation op, List<ProductionOperation> orderOps) {
        return ProductionOperationDto.from(op, availableQuantityFor(op, orderOps));
    }

    private ProductionOrderDetail detail(ProductionOrder po) {
        List<ProductionOperation> orderOps = ops.findByProductionOrderIdOrderBySequenceAsc(po.getId());
        return new ProductionOrderDetail(ProductionOrderDto.from(po),
            orderOps.stream().map(op -> toDto(op, orderOps)).toList(),
            reqs.findByProductionOrderId(po.getId()).stream().map(MaterialRequirementDto::from).toList());
    }
}
