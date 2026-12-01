package com.printflow.order.service;

import com.printflow.order.domain.*;
import com.printflow.order.remote.RemoteServices;
import com.printflow.order.repository.*;
import com.printflow.order.security.CurrentUser;
import com.printflow.order.web.dto.*;
import com.printflow.order.web.dto.Details.OrderDetail;
import com.printflow.order.web.dto.Requests.*;
import com.printflow.order.web.error.*;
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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    /** Allowed lifecycle transitions (spec 2.2 / guide 0.2). */
    static final Map<OrderStatus, Set<OrderStatus>> GRAPH = Map.of(
        OrderStatus.DRAFT, Set.of(OrderStatus.CONFIRMED, OrderStatus.CANCELLED),
        OrderStatus.CONFIRMED, Set.of(OrderStatus.IN_PRODUCTION, OrderStatus.CANCELLED),
        OrderStatus.IN_PRODUCTION, Set.of(OrderStatus.QUALITY_CHECK),
        OrderStatus.QUALITY_CHECK, Set.of(OrderStatus.READY, OrderStatus.IN_PRODUCTION),
        OrderStatus.READY, Set.of(OrderStatus.SHIPPED),
        OrderStatus.SHIPPED, Set.of(OrderStatus.DELIVERED),
        OrderStatus.DELIVERED, Set.of(),
        OrderStatus.CANCELLED, Set.of());

    private final SalesOrderRepository orders;
    private final OrderItemRepository items;
    private final OrderStatusHistoryRepository history;
    private final RemoteServices remote;
    private final PricingService pricing;
    private final TransactionTemplate tx;
    private final com.printflow.order.platform.outbox.OutboxService outbox;

    public OrderService(SalesOrderRepository orders, OrderItemRepository items, OrderStatusHistoryRepository history,
                        RemoteServices remote, PricingService pricing, TransactionTemplate tx,
                        com.printflow.order.platform.outbox.OutboxService outbox) {
        this.orders = orders; this.items = items; this.history = history; this.remote = remote; this.pricing = pricing; this.tx = tx; this.outbox = outbox;
    }

    static String[] rolesFor(OrderStatus from, OrderStatus to) {
        return switch (to) {
            case CONFIRMED, CANCELLED -> new String[] {"ADMIN", "SALES"};
            case IN_PRODUCTION -> from == OrderStatus.QUALITY_CHECK
                ? new String[] {"ADMIN", "QUALITY", "PRODUCTION_MANAGER", "SERVICE"}   // rework after a failed inspection
                : new String[] {"ADMIN", "PRODUCTION_MANAGER", "OPERATOR", "SERVICE"};
            case QUALITY_CHECK -> new String[] {"ADMIN", "PRODUCTION_MANAGER", "OPERATOR", "SERVICE"};
            case READY -> new String[] {"ADMIN", "QUALITY"};
            case SHIPPED, DELIVERED -> new String[] {"ADMIN", "MANAGER", "SALES"};
            default -> new String[] {"ADMIN"};
        };
    }

    public static String newOrderNumber() {
        return "PF-" + LocalDate.now().getYear() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    // ------------------------------------------------------------------ create
    /** Customer portal: the customer is the caller (resolved from the token), never taken from the request. */
    public OrderDetail createForMe(CreateMyOrder req) {
        RemoteServices.CustomerView me = remote.currentCustomer();
        return doCreate(new CreateOrder(me.id(), req.requiredDate(), req.notes(), req.items()), me);
    }

    public OrderDetail create(CreateOrder req) {
        return doCreate(req, remote.customer(req.customerId()));
    }

    private OrderDetail doCreate(CreateOrder req, RemoteServices.CustomerView c) {
        if (!Boolean.TRUE.equals(c.active())) throw new ConflictException("Customer is not active");
        List<PricingService.Priced> priced = req.items().stream().map(l -> pricing.price(l.productVariantId(), l.quantity())).toList();
        return tx.execute(st -> {
            SalesOrder o = new SalesOrder();
            o.setOrderNumber(newOrderNumber()); o.setCustomerId(req.customerId()); o.setRequiredDate(req.requiredDate()); o.setNotes(req.notes());
            o = orders.save(o);
            BigDecimal total = BigDecimal.ZERO;
            for (int i = 0; i < req.items().size(); i++) {
                Line l = req.items().get(i); PricingService.Priced p = priced.get(i);
                OrderItem it = new OrderItem();
                it.setOrderId(o.getId()); it.setProductId(p.productId()); it.setProductVariantId(p.variantId()); it.setDescription(p.description());
                it.setQuantity(l.quantity()); it.setUnitPrice(p.unitPrice()); it.setArtworkVersionId(l.artworkVersionId()); it.setCustomizationNotes(l.customizationNotes());
                items.save(it);
                total = total.add(p.unitPrice().multiply(BigDecimal.valueOf(l.quantity())));
            }
            o.setTotalAmount(total);
            o = orders.save(o);
            record(o.getId(), null, OrderStatus.DRAFT, "Order created");
            return detail(o, false);
        });
    }

    @Transactional
    public OrderDetail createFromQuote(Quote q, List<QuoteLine> qlines) {
        SalesOrder o = new SalesOrder();
        o.setOrderNumber(newOrderNumber()); o.setCustomerId(q.getCustomerId()); o.setQuoteId(q.getId()); o.setTotalAmount(q.getTotalAmount());
        o.setNotes(q.getNotes());
        o = orders.save(o);
        for (QuoteLine l : qlines) {
            OrderItem it = new OrderItem();
            it.setOrderId(o.getId()); it.setProductId(l.getProductId()); it.setProductVariantId(l.getProductVariantId()); it.setDescription(l.getDescription());
            it.setQuantity(l.getQuantity()); it.setUnitPrice(l.getUnitPrice()); it.setArtworkVersionId(l.getArtworkVersionId()); it.setCustomizationNotes(l.getCustomizationNotes());
            items.save(it);
        }
        record(o.getId(), null, OrderStatus.DRAFT, "Created from accepted quote " + q.getId());
        return detail(o, false);
    }

    // ------------------------------------------------------------------ read
    public OrderDetail get(UUID id) { SalesOrder o = find(id); return detail(o, o.getProductionOrderId() != null); }

    public Page<SalesOrderDto> list(OrderStatus status, UUID customerId, Pageable p) {
        Specification<SalesOrder> s = (r, q, cb) -> cb.conjunction();
        if (status != null) s = s.and((r, q, cb) -> cb.equal(r.get("status"), status));
        if (customerId != null) s = s.and((r, q, cb) -> cb.equal(r.get("customerId"), customerId));
        return orders.findAll(s, p).map(SalesOrderDto::from);
    }

    public Page<SalesOrderDto> mine(Pageable p) {
        UUID me = remote.currentCustomer().id();
        return orders.findByCustomerId(me, p).map(SalesOrderDto::from);
    }

    /** A customer-portal user can only see their own orders. */
    public void assertCanView(OrderDetail d) {
        if (CurrentUser.hasAnyRole("CUSTOMER") && !CurrentUser.hasAnyRole("ADMIN", "SALES", "MANAGER")) {
            UUID me = remote.currentCustomer().id();
            if (!me.equals(d.order().customerId())) throw new AccessDeniedException("Not your order");
        }
    }

    public Map<String, Long> stats() {
        Map<String, Long> out = new LinkedHashMap<>();
        for (OrderStatus s : OrderStatus.values()) out.put(s.name(), 0L);
        for (Object[] row : orders.countByStatus()) out.put(row[0].toString(), (Long) row[1]);
        return out;
    }

    // ------------------------------------------------------------------ confirm
    public OrderDetail confirm(UUID id) {
        SalesOrder confirmed = tx.execute(st -> {
            SalesOrder o = find(id);
            if (o.getStatus() != OrderStatus.DRAFT) throw new ConflictException("Only a DRAFT order can be confirmed (is " + o.getStatus() + ")");
            List<OrderItem> its = items.findByOrderId(id);
            // RG01: customer, at least one line, positive quantities
            if (its.isEmpty()) throw new ConflictException("RG01: an order needs at least one line");
            for (OrderItem it : its) if (it.getQuantity() == null || it.getQuantity() <= 0) throw new ConflictException("RG01: quantities must be positive");
            return o;
        });
        // RG02 / specifications validated: every line needs an APPROVED artwork (remote check, outside the DB transaction)
        for (OrderItem it : items.findByOrderId(id)) {
            if (it.getArtworkVersionId() == null) throw new ConflictException("RG02: line '" + it.getDescription() + "' has no artwork version");
            RemoteServices.ArtworkVersionView a = remote.artworkVersion(it.getArtworkVersionId());
            if (!"APPROVED".equals(a.status())) throw new ConflictException("RG02: artwork version " + a.id() + " is " + a.status() + ", not APPROVED");
        }
        tx.executeWithoutResult(st -> {
            SalesOrder o = find(id);
            if (o.getStatus() != OrderStatus.DRAFT) throw new ConflictException("Order status changed concurrently");
            o.setStatus(OrderStatus.CONFIRMED);
            orders.save(o);
            record(id, OrderStatus.DRAFT, OrderStatus.CONFIRMED, "Confirmed");
            // Transactional outbox: the production order is guaranteed to be created even if production-service is down right now.
            outbox.enqueue("LINK_PRODUCTION", id, null, "LINK_PRODUCTION:" + id);
        });
        boolean linked = linkProduction(id);
        return detail(find(id), linked);
    }

    /** Creates (idempotently, keyed by orderId) the production order. A failure never loses the confirmation: it can be retried. */
    public boolean linkProduction(UUID id) {
        try { linkProductionOrThrow(id); return true; }
        catch (RuntimeException e) {
            log.warn("Production order creation failed for order {}: {} (the outbox will retry automatically)", id, e.getMessage());
            return false;
        }
    }

    /** Idempotent: production-service keys the production order by orderId, and an already linked order is a no-op. Used by the outbox. */
    public void linkProductionOrThrow(UUID id) {
        SalesOrder o = find(id);
        if (o.getProductionOrderId() != null) return;
        if (o.getStatus() == OrderStatus.CANCELLED) return;
        int qty = items.findByOrderId(id).stream().mapToInt(OrderItem::getQuantity).sum();
        RemoteServices.ProductionOrderView po = remote.createProductionOrder(new RemoteServices.ProductionOrderRequest(id, o.getOrderNumber(), qty, o.getRequiredDate()));
        tx.executeWithoutResult(st -> { SalesOrder x = find(id); if (x.getProductionOrderId() == null) { x.setProductionOrderId(po.id()); orders.save(x); } });
    }

    public OrderDetail retryProduction(UUID id) {
        SalesOrder o = find(id);
        if (o.getStatus() != OrderStatus.CONFIRMED && o.getStatus() != OrderStatus.IN_PRODUCTION)
            throw new ConflictException("Order is " + o.getStatus() + ", production cannot be (re)created");
        return detail(find(id), linkProduction(id));
    }

    // ------------------------------------------------------------------ transitions
    @Transactional
    public OrderDetail transition(UUID id, OrderStatus to, String comment) {
        SalesOrder o = find(id);
        OrderStatus from = o.getStatus();
        if (to == OrderStatus.CONFIRMED) throw new ConflictException("Use POST /api/orders/{id}/confirm");
        if (from == to && CurrentUser.hasAnyRole(rolesFor(from, to))) return detail(o, o.getProductionOrderId() != null);   // idempotent replay (outbox retries)
        if (!GRAPH.get(from).contains(to)) throw new ConflictException("Transition " + from + " -> " + to + " is not allowed");
        if (!CurrentUser.hasAnyRole(rolesFor(from, to))) throw new AccessDeniedException("Role not allowed for " + from + " -> " + to);
        o.setStatus(to);
        orders.save(o);
        record(id, from, to, comment);
        return detail(o, o.getProductionOrderId() != null);
    }

    // ------------------------------------------------------------------ helpers
    private SalesOrder find(UUID id) { return orders.findById(id).orElseThrow(() -> new NotFoundException("Order " + id + " not found")); }

    private void record(UUID orderId, OrderStatus from, OrderStatus to, String comment) {
        OrderStatusHistory h = new OrderStatusHistory();   // RG11: author + date on every status change
        h.setOrderId(orderId); h.setFromStatus(from == null ? null : from.name()); h.setToStatus(to.name());
        h.setChangedBy(CurrentUser.username()); h.setChangedAt(Instant.now()); h.setComment(comment);
        history.save(h);
    }

    private OrderDetail detail(SalesOrder o, boolean linked) {
        return new OrderDetail(SalesOrderDto.from(o), items.findByOrderId(o.getId()).stream().map(OrderItemDto::from).toList(),
            history.findByOrderIdOrderByChangedAtAsc(o.getId()).stream().map(OrderStatusHistoryDto::from).toList(), linked);
    }
}
