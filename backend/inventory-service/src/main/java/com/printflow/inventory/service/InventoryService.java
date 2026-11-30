package com.printflow.inventory.service;

import com.printflow.inventory.domain.*;
import com.printflow.inventory.repository.*;
import com.printflow.inventory.security.CurrentUser;
import com.printflow.inventory.web.dto.*;
import com.printflow.inventory.web.dto.Requests.*;
import com.printflow.inventory.web.error.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock rules: RG04 (a reservation can never make the available stock negative, and is traceable),
 * RG05 (movements are append-only; corrections are ADJUSTMENT movements).
 * Material rows are locked (SELECT ... FOR UPDATE) while stock changes, so concurrent requests cannot oversell.
 */
@Service
public class InventoryService {
    private final MaterialRepository materials;
    private final StockMovementRepository movements;
    private final StockReservationRepository reservations;

    public InventoryService(MaterialRepository materials, StockMovementRepository movements, StockReservationRepository reservations) {
        this.materials = materials; this.movements = movements; this.reservations = reservations;
    }

    static BigDecimal available(Material m) { return m.getOnHand().subtract(m.getReserved()); }

    private Material lock(UUID id) { return materials.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Material " + id + " not found")); }

    @Transactional
    public StockMovementDto move(Movement r) {
        Material m = lock(r.materialId());
        BigDecimal q = r.quantity();
        if (r.type() != MovementType.ADJUSTMENT && q.signum() <= 0) throw new BadRequestException("Quantity must be positive for " + r.type());
        if (r.type() == MovementType.ADJUSTMENT && q.signum() == 0) throw new BadRequestException("Adjustment quantity must not be zero");
        switch (r.type()) {
            case RECEIPT -> m.setOnHand(m.getOnHand().add(q));
            case ISSUE, CONSUMPTION -> {
                if (q.compareTo(available(m)) > 0) throw new ConflictException("Insufficient available stock for " + m.getSku() + ": available " + available(m) + ", requested " + q);
                m.setOnHand(m.getOnHand().subtract(q));
            }
            case ADJUSTMENT -> {
                BigDecimal after = m.getOnHand().add(q);
                if (after.compareTo(m.getReserved()) < 0) throw new ConflictException("Adjustment would leave on-hand (" + after + ") below reserved (" + m.getReserved() + ")");
                m.setOnHand(after);
            }
        }
        materials.save(m);
        return StockMovementDto.from(log(m.getId(), r.type(), q, r.reason(), r.reference()));
    }

    private StockMovement log(UUID materialId, MovementType type, BigDecimal q, String reason, String ref) {
        StockMovement mv = new StockMovement();
        mv.setMaterialId(materialId); mv.setType(type); mv.setQuantity(q); mv.setReason(reason); mv.setReference(ref);
        mv.setCreatedBy(CurrentUser.username());
        return movements.save(mv);
    }

    @Transactional
    public StockReservationDto reserve(Reserve r) {
        Material m = lock(r.materialId());            // row lock: concurrent identical requests are serialised
        // Idempotence: a retry of the same (production order, material) request returns the reservation that already exists.
        for (StockReservation old : reservations.findByProductionOrderId(r.productionOrderId())) {
            if (old.getMaterialId().equals(m.getId()) && (old.getStatus() == ReservationStatus.RESERVED || old.getStatus() == ReservationStatus.PARTIALLY_RESERVED))
                return StockReservationDto.from(old);
        }
        BigDecimal avail = available(m);
        StockReservation res = new StockReservation();
        res.setMaterialId(m.getId()); res.setProductionOrderId(r.productionOrderId()); res.setRequestedQuantity(r.quantity());
        if (avail.compareTo(r.quantity()) >= 0) {
            res.setReservedQuantity(r.quantity()); res.setStatus(ReservationStatus.RESERVED);
        } else if (Boolean.TRUE.equals(r.allowPartial()) && avail.signum() > 0) {
            res.setReservedQuantity(avail); res.setStatus(ReservationStatus.PARTIALLY_RESERVED);
        } else {
            throw new ConflictException("RG04: insufficient stock for " + m.getSku() + ": available " + avail + ", requested " + r.quantity());
        }
        m.setReserved(m.getReserved().add(res.getReservedQuantity()));
        materials.save(m);
        return StockReservationDto.from(reservations.save(res));
    }

    @Transactional
    public StockReservationDto release(UUID id) {
        StockReservation res = findRes(id);
        if (res.getStatus() == ReservationStatus.RELEASED) return StockReservationDto.from(res);   // idempotent
        requireActive(res, "released");
        Material m = lock(res.getMaterialId());
        m.setReserved(m.getReserved().subtract(res.getReservedQuantity()));
        materials.save(m);
        res.setStatus(ReservationStatus.RELEASED);
        return StockReservationDto.from(reservations.save(res));
    }

    @Transactional
    public StockReservationDto consume(UUID id) {
        StockReservation res = findRes(id);
        if (res.getStatus() == ReservationStatus.CONSUMED) return StockReservationDto.from(res);   // idempotent
        requireActive(res, "consumed");
        Material m = lock(res.getMaterialId());
        m.setReserved(m.getReserved().subtract(res.getReservedQuantity()));
        m.setOnHand(m.getOnHand().subtract(res.getReservedQuantity()));
        materials.save(m);
        res.setStatus(ReservationStatus.CONSUMED);
        log(m.getId(), MovementType.CONSUMPTION, res.getReservedQuantity(), "Production consumption", res.getProductionOrderId().toString());
        return StockReservationDto.from(reservations.save(res));
    }

    private void requireActive(StockReservation r, String verb) {
        if (r.getStatus() != ReservationStatus.RESERVED && r.getStatus() != ReservationStatus.PARTIALLY_RESERVED)
            throw new ConflictException("Reservation is " + r.getStatus() + " and cannot be " + verb);
    }

    private StockReservation findRes(UUID id) { return reservations.findById(id).orElseThrow(() -> new NotFoundException("Reservation " + id + " not found")); }

    public List<StockReservationDto> reservationsFor(UUID productionOrderId) { return reservations.findByProductionOrderId(productionOrderId).stream().map(StockReservationDto::from).toList(); }

    static StockView view(Material m) {
        BigDecimal av = available(m);
        return new StockView(m.getId(), m.getSku(), m.getName(), m.getUnit(), m.getOnHand(), m.getReserved(), av, m.getMinThreshold(), av.compareTo(m.getMinThreshold()) <= 0);
    }

    public Page<StockView> stocks(Pageable p) { return materials.findAll(p).map(InventoryService::view); }

    /** Low-stock alerts: available quantity at or under the minimum threshold. */
    public List<StockView> alerts() {
        return materials.findAll().stream().filter(Material::getActive).map(InventoryService::view).filter(StockView::low).toList();
    }
}
