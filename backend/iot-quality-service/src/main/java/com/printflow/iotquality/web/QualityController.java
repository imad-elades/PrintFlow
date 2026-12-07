package com.printflow.iotquality.web;

import com.printflow.iotquality.domain.*;
import com.printflow.iotquality.repository.*;
import com.printflow.iotquality.service.QualityService;
import com.printflow.iotquality.service.TelemetryIngestService;
import com.printflow.iotquality.security.CurrentUser;
import com.printflow.iotquality.web.dto.*;
import com.printflow.iotquality.web.dto.Requests.*;
import com.printflow.iotquality.web.error.*;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class QualityController {
    private static final String READ = "hasAnyAuthority('ROLE_ADMIN','ROLE_MANAGER','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR','ROLE_QUALITY','ROLE_MAINTENANCE','ROLE_SERVICE')";
    private static final String QUALITY = "hasAnyAuthority('ROLE_ADMIN','ROLE_QUALITY')";
    private final QualityService quality;
    private final QualityInspectionRepository inspections;
    private final TelemetryRepository telemetry;
    private final MachineRepository machines;
    private final MaintenanceOrderRepository maintenance;
    private final TelemetryIngestService ingest;
    private final MachineEventRepository eventRepo;
    private final DefectRepository defects;

    public QualityController(QualityService quality, QualityInspectionRepository inspections, TelemetryRepository telemetry,
                             MachineRepository machines, MaintenanceOrderRepository maintenance, TelemetryIngestService ingest, MachineEventRepository eventRepo, DefectRepository defects) {
        this.defects = defects;
        this.eventRepo = eventRepo;
        this.quality = quality; this.inspections = inspections; this.telemetry = telemetry; this.machines = machines; this.maintenance = maintenance; this.ingest = ingest;
    }

    // ---- inspections
    @PostMapping("/quality-inspections") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(QUALITY)
    public InspectionOutcome inspect(@Valid @RequestBody Inspection in) { return quality.inspect(in); }

    @GetMapping("/quality-inspections") @PreAuthorize(READ)
    public Page<QualityInspectionDto> inspections(@RequestParam(required = false) UUID productionOrderId, @RequestParam(required = false) InspectionResult result,
                                                  @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable p) {
        Specification<QualityInspection> s = (r, q, cb) -> cb.conjunction();
        if (productionOrderId != null) s = s.and((r, q, cb) -> cb.equal(r.get("productionOrderId"), productionOrderId));
        if (result != null) s = s.and((r, q, cb) -> cb.equal(r.get("result"), result));
        return inspections.findAll(s, p).map(QualityInspectionDto::from);
    }

    @GetMapping("/quality-inspections/{id}") @PreAuthorize(READ)
    public QualityInspectionDto inspection(@PathVariable UUID id) {
        return inspections.findById(id).map(QualityInspectionDto::from).orElseThrow(() -> new NotFoundException("Inspection " + id + " not found"));
    }

    @GetMapping("/quality/pareto") @PreAuthorize(READ)
    public java.util.List<java.util.Map<String, Object>> pareto() {
        var rows = defects.pareto(); long total = rows.stream().mapToLong(r -> ((Number) r[1]).longValue()).sum(); long cum = 0;
        var out = new java.util.ArrayList<java.util.Map<String, Object>>();
        for (Object[] r : rows) { long q = ((Number) r[1]).longValue(); cum += q;
            out.add(java.util.Map.of("type", r[0], "quantity", q, "cumulativePercent", total == 0 ? 0 : Math.round(1000.0 * cum / total) / 10.0)); }
        return out;
    }

    @GetMapping("/quality/kpis") @PreAuthorize(READ)
    public Kpis kpis() { return quality.kpis(); }

    // ---- telemetry
    /** Newest point of every machine (one row per machine, whatever the telemetry volume of the others). */
    @GetMapping("/telemetry/latest") @PreAuthorize(READ)
    public Map<String, Object> latestTelemetry() {
        List<TelemetryDto> out = new ArrayList<>();
        for (Machine m : machines.findAll()) telemetry.findFirstByMachineIdOrderByRecordedAtDesc(m.getId()).ifPresent(t -> out.add(TelemetryDto.from(t)));
        return Map.of("content", out);
    }
    @GetMapping("/telemetry") @PreAuthorize(READ)
    public Page<TelemetryDto> telemetry(@RequestParam(required = false) UUID machineId, @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to,
                                        @PageableDefault(size = 50, sort = "recordedAt", direction = Sort.Direction.DESC) Pageable p) {
        Specification<Telemetry> s = (r, q, cb) -> cb.conjunction();
        if (machineId != null) s = s.and((r, q, cb) -> cb.equal(r.get("machineId"), machineId));
        if (from != null) s = s.and((r, q, cb) -> cb.greaterThanOrEqualTo(r.get("recordedAt"), from));
        if (to != null) s = s.and((r, q, cb) -> cb.lessThanOrEqualTo(r.get("recordedAt"), to));
        return telemetry.findAll(s, p).map(TelemetryDto::from);
    }

    @GetMapping("/machines/{id}/telemetry/latest") @PreAuthorize(READ)
    public TelemetryDto latest(@PathVariable UUID id) {
        return telemetry.findFirstByMachineIdOrderByRecordedAtDesc(id).map(TelemetryDto::from).orElseThrow(() -> new NotFoundException("No telemetry for machine " + id));
    }

    /** HTTP ingestion (tests / environments without MQTT). The normal path is MQTT. */
    @PostMapping("/telemetry") @ResponseStatus(HttpStatus.ACCEPTED) @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_MAINTENANCE')")
    public void push(@Valid @RequestBody TelemetryIn t) {
        Machine m = machines.findById(t.machineId()).orElseThrow(() -> new NotFoundException("Machine " + t.machineId() + " not found"));
        ingest.store(m.getCode(), new TelemetryIngestService.Payload(m.getCode(), t.recordedAt(), t.status(), t.temperature(), t.counter(), t.speed(), t.cycleTimeSeconds(), t.metrics() == null ? null : new java.util.HashMap<String, Object>(t.metrics())));
    }

    // ---- maintenance (simple requests)
    @PostMapping("/maintenance-orders") @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_MAINTENANCE','ROLE_QUALITY','ROLE_PRODUCTION_MANAGER','ROLE_OPERATOR')")
    public MaintenanceOrderDto requestMaintenance(@Valid @RequestBody MaintenanceRequest r) {
        if (!machines.existsById(r.machineId())) throw new NotFoundException("Machine " + r.machineId() + " not found");
        MaintenanceOrder m = new MaintenanceOrder();
        m.setMachineId(r.machineId()); m.setTitle(r.title()); m.setDescription(r.description()); m.setPriority(r.priority());
        m.setRequestedBy(CurrentUser.username());
        return MaintenanceOrderDto.from(maintenance.save(m));
    }

    public record MaintenanceRequest(@jakarta.validation.constraints.NotNull UUID machineId, @jakarta.validation.constraints.NotBlank String title, String description,
                                     @jakarta.validation.constraints.NotNull MaintenancePriority priority) {}

    @GetMapping("/maintenance-orders") @PreAuthorize(READ)
    public Page<MaintenanceOrderDto> maintenance(@RequestParam(required = false) UUID machineId, @RequestParam(required = false) MaintenanceStatus status,
                                                 @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable p) {
        Specification<MaintenanceOrder> s = (r, q, cb) -> cb.conjunction();
        if (machineId != null) s = s.and((r, q, cb) -> cb.equal(r.get("machineId"), machineId));
        if (status != null) s = s.and((r, q, cb) -> cb.equal(r.get("status"), status));
        return maintenance.findAll(s, p).map(MaintenanceOrderDto::from);
    }

    public record StatusChange(@jakarta.validation.constraints.NotNull MaintenanceStatus status) {}

    @PostMapping("/maintenance-orders/{id}/status") @Transactional
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN','ROLE_MAINTENANCE')")
    public MaintenanceOrderDto setStatus(@PathVariable UUID id, @Valid @RequestBody StatusChange c) {
        MaintenanceOrder m = maintenance.findById(id).orElseThrow(() -> new NotFoundException("MaintenanceOrder " + id + " not found"));
        if (m.getStatus() == MaintenanceStatus.DONE || m.getStatus() == MaintenanceStatus.CANCELLED) throw new ConflictException("Maintenance order already " + m.getStatus());
        m.setStatus(c.status());
        if (c.status() == MaintenanceStatus.DONE || c.status() == MaintenanceStatus.CANCELLED) m.setClosedAt(Instant.now());
        return MaintenanceOrderDto.from(maintenance.save(m));
    }

    // ---- machine events (read)
    @GetMapping("/machine-events") @PreAuthorize(READ)
    public Page<MachineEventDto> events(@RequestParam(required = false) UUID machineId, @RequestParam(required = false) EventType type, @RequestParam(required = false) EventSeverity severity,
                                        @PageableDefault(size = 50, sort = "occurredAt", direction = Sort.Direction.DESC) Pageable p) {
        Specification<MachineEvent> s = (r, q, cb) -> cb.conjunction();
        if (machineId != null) s = s.and((r, q, cb) -> cb.equal(r.get("machineId"), machineId));
        if (type != null) s = s.and((r, q, cb) -> cb.equal(r.get("type"), type));
        if (severity != null) s = s.and((r, q, cb) -> cb.equal(r.get("severity"), severity));
        return eventRepo.findAll(s, p).map(MachineEventDto::from);
    }
}
