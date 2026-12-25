package com.hanchi.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 주문 하나의 결과. 처음 정해진 상태는 바뀌지 않고, 승인한 결제의 환불 합계만 늘어난다. */
@Entity
class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long merchantId;

    @Column(nullable = false, updatable = false, length = 64)
    private String orderId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, updatable = false)
    private PaymentStatus status;

    /** 금액과 카드번호의 해시. 같은 주문번호로 다른 결제를 보냈는지 가려낸다. 막은 주문은 null */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(updatable = false, length = 64)
    private String requestHash;

    /** 거절한 이유. 승인했으면 null */
    @Column(updatable = false, length = 40)
    private String reason;

    /** 돈이 나간 계좌. 승인하지 않았으면 null */
    @Column(updatable = false)
    private Long accountId;

    @Column(updatable = false)
    private Long transactionId;

    @Column(nullable = false, updatable = false)
    private long amount;

    @Column(nullable = false)
    private long refundedAmount;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Payment() {
    }

    private Payment(Long merchantId, String orderId, PaymentStatus status, String requestHash, String reason,
            long amount, LocalDateTime now) {
        this.merchantId = merchantId;
        this.orderId = orderId;
        this.status = status;
        this.requestHash = requestHash;
        this.reason = reason;
        this.amount = amount;
        this.createdAt = now;
    }

    static Payment approved(Long merchantId, String orderId, String requestHash, Long accountId, Long transactionId,
            long amount, LocalDateTime now) {
        Payment payment =
                new Payment(merchantId, orderId, PaymentStatus.APPROVED, requestHash, null, amount, now);
        payment.accountId = accountId;
        payment.transactionId = transactionId;
        return payment;
    }

    static Payment declined(Long merchantId, String orderId, String requestHash, String reason, long amount,
            LocalDateTime now) {
        return new Payment(merchantId, orderId, PaymentStatus.DECLINED, requestHash, reason, amount, now);
    }

    static Payment blocked(Long merchantId, String orderId, LocalDateTime now) {
        return new Payment(merchantId, orderId, PaymentStatus.BLOCKED, null, "BLOCKED", 0, now);
    }

    void addRefund(long amount) {
        refundedAmount += amount;
    }

    Long getId() {
        return id;
    }

    PaymentStatus getStatus() {
        return status;
    }

    String getRequestHash() {
        return requestHash;
    }

    String getReason() {
        return reason;
    }

    Long getAccountId() {
        return accountId;
    }

    Long getTransactionId() {
        return transactionId;
    }

    long getAmount() {
        return amount;
    }

    long getRefundedAmount() {
        return refundedAmount;
    }
}
