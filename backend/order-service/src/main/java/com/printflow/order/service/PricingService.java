package com.printflow.order.service;

import com.printflow.order.remote.RemoteServices;
import com.printflow.order.web.error.ConflictException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Price = (product base price + variant extra) with a volume discount: 5% from 50 pieces, 10% from 100. */
@Service
public class PricingService {
    public record Priced(UUID productId, UUID variantId, String description, BigDecimal unitPrice) {}

    private final RemoteServices remote;
    public PricingService(RemoteServices remote) { this.remote = remote; }

    public static BigDecimal discount(int quantity) {
        if (quantity >= 100) return new BigDecimal("0.10");
        if (quantity >= 50) return new BigDecimal("0.05");
        return BigDecimal.ZERO;
    }

    public Priced price(UUID variantId, int quantity) {
        RemoteServices.VariantView v = remote.variant(variantId);
        if (!Boolean.TRUE.equals(v.active())) throw new ConflictException("Variant " + v.sku() + " is not active");
        RemoteServices.ProductView p = remote.product(v.productId());
        if (!Boolean.TRUE.equals(p.active())) throw new ConflictException("Product " + p.name() + " is not active");
        BigDecimal extra = v.extraPrice() == null ? BigDecimal.ZERO : v.extraPrice();
        BigDecimal unit = p.basePrice().add(extra).multiply(BigDecimal.ONE.subtract(discount(quantity))).setScale(2, RoundingMode.HALF_UP);
        return new Priced(p.id(), v.id(), p.name() + " / " + v.sku(), unit);
    }
}
