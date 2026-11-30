package com.printflow.order.service;

import com.printflow.order.domain.*;
import com.printflow.order.remote.RemoteServices;
import com.printflow.order.repository.*;
import com.printflow.order.web.dto.*;
import com.printflow.order.web.dto.Details.*;
import com.printflow.order.web.dto.Requests.*;
import com.printflow.order.web.error.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuoteService {
    private final QuoteRepository quotes;
    private final QuoteLineRepository lines;
    private final RemoteServices remote;
    private final PricingService pricing;
    private final OrderService orders;
    private final org.springframework.transaction.support.TransactionTemplate tx;

    public QuoteService(QuoteRepository quotes, QuoteLineRepository lines, RemoteServices remote, PricingService pricing, OrderService orders,
                        org.springframework.transaction.support.TransactionTemplate tx) {
        this.tx = tx;
        this.quotes = quotes; this.lines = lines; this.remote = remote; this.pricing = pricing; this.orders = orders;
    }

    public QuoteDetail create(CreateQuote req) {
        RemoteServices.CustomerView c = remote.customer(req.customerId());
        if (!Boolean.TRUE.equals(c.active())) throw new ConflictException("Customer is not active");
        // pricing involves remote calls: done before the DB transaction
        List<PricingService.Priced> priced = req.lines().stream().map(l -> pricing.price(l.productVariantId(), l.quantity())).toList();
        return tx.execute(st -> persist(req, priced));
    }

    QuoteDetail persist(CreateQuote req, List<PricingService.Priced> priced) {
        Quote q = new Quote();
        q.setCustomerId(req.customerId());
        q.setValidUntil(req.validUntil() != null ? req.validUntil() : LocalDate.now().plusDays(30));
        q.setNotes(req.notes());
        q = quotes.save(q);
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < req.lines().size(); i++) {
            Line l = req.lines().get(i);
            PricingService.Priced p = priced.get(i);
            QuoteLine ql = new QuoteLine();
            ql.setQuoteId(q.getId()); ql.setProductId(p.productId()); ql.setProductVariantId(p.variantId());
            ql.setDescription(p.description()); ql.setQuantity(l.quantity()); ql.setUnitPrice(p.unitPrice());
            ql.setArtworkVersionId(l.artworkVersionId()); ql.setCustomizationNotes(l.customizationNotes());
            lines.save(ql);
            total = total.add(p.unitPrice().multiply(BigDecimal.valueOf(l.quantity())));
        }
        q.setTotalAmount(total);
        return detail(quotes.save(q));
    }

    public QuoteDetail get(UUID id) { return detail(find(id)); }

    public Page<QuoteDto> list(UUID customerId, QuoteStatus status, Pageable p) {
        Specification<Quote> s = (r, q, cb) -> cb.conjunction();
        if (customerId != null) s = s.and((r, q, cb) -> cb.equal(r.get("customerId"), customerId));
        if (status != null) s = s.and((r, q, cb) -> cb.equal(r.get("status"), status));
        return quotes.findAll(s, p).map(QuoteDto::from);
    }

    @Transactional
    public QuoteDetail send(UUID id) {
        Quote q = find(id);
        if (q.getStatus() != QuoteStatus.DRAFT) throw new ConflictException("Only a DRAFT quote can be sent (is " + q.getStatus() + ")");
        q.setStatus(QuoteStatus.SENT);
        return detail(quotes.save(q));
    }

    @Transactional
    public QuoteDetail reject(UUID id) {
        Quote q = find(id);
        if (q.getStatus() != QuoteStatus.SENT) throw new ConflictException("Only a SENT quote can be rejected (is " + q.getStatus() + ")");
        q.setStatus(QuoteStatus.REJECTED);
        return detail(quotes.save(q));
    }

    /** Quote accepted by the customer: the quote becomes a DRAFT order (it still has to be confirmed). */
    @Transactional
    public OrderDetail accept(UUID id) {
        Quote q = find(id);
        if (q.getStatus() != QuoteStatus.SENT) throw new ConflictException("Only a SENT quote can be accepted (is " + q.getStatus() + ")");
        if (q.getValidUntil() != null && q.getValidUntil().isBefore(LocalDate.now())) {
            q.setStatus(QuoteStatus.EXPIRED);
            quotes.save(q);
            throw new ConflictException("Quote expired on " + q.getValidUntil());
        }
        q.setStatus(QuoteStatus.ACCEPTED);
        quotes.save(q);
        return orders.createFromQuote(q, lines.findByQuoteId(q.getId()));
    }

    private Quote find(UUID id) { return quotes.findById(id).orElseThrow(() -> new NotFoundException("Quote " + id + " not found")); }
    private QuoteDetail detail(Quote q) { return new QuoteDetail(QuoteDto.from(q), lines.findByQuoteId(q.getId()).stream().map(QuoteLineDto::from).toList()); }
}
