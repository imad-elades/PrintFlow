package com.printflow.payment.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments")
public class Payment {
    public enum Status { REQUIRES_PAYMENT, SUCCEEDED, FAILED, REFUNDED }

    @Id public UUID id;
    @Column(nullable = false) public UUID orderId;
    @Column(nullable = false) public String orderNumber;
    @Column(nullable = false) public UUID customerId;
    @Column(nullable = false, precision = 12, scale = 2) public BigDecimal amount;
    @Column(nullable = false, length = 3) public String currency;
    @Enumerated(EnumType.STRING) @Column(nullable = false) public Status status;
    /** TEST_CARD, COD, BANK_TRANSFER, YOUCANPAY, PAYPAL, CMI (V2). */
    @Column(nullable = false) public String method;
    /** simulator, cod, transfer, youcanpay, paypal, cmi. */
    @Column(nullable = false) public String provider;
    /** Provider reference: "pi_..." (simulator), "ycp:<txId>|<token>", "pp:<orderId>|<charge>", "cmi:<rnd>|tx:<transId>". */
    public String providerRef;
    /** Card brand + last 4 only (simulator); a full card number is never stored. */
    public String cardBrand;
    public String cardLast4;
    public String receiptEmail;
    public String createdBy;
    public String failureReason;
    @Column(nullable = false) public Instant createdAt;
    @Column(nullable = false) public Instant updatedAt;
    @Version public long version;
}
