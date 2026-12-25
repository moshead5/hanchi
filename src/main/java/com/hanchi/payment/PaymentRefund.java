package com.hanchi.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.LocalDateTime;
import org.hibernate.annotations.Immutable;

/** 성공한 환불. 거절한 환불은 저장하지 않으므로 같은 키로 다시 보내면 다시 판단한다. */
@Entity
@Immutable
class PaymentRefund {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long merchantId;

    @Column(nullable = false, length = 64)
    private String refundKey;

    @Column(nullable = false)
    private Long paymentId;

    @Column(nullable = false)
    private Long transactionId;

    @Column(nullable = false)
    private long amount;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    protected PaymentRefund() {
    }

    PaymentRefund(Long merchantId, String refundKey, Long paymentId, Long transactionId, long amount,
            LocalDateTime now) {
        this.merchantId = merchantId;
        this.refundKey = refundKey;
        this.paymentId = paymentId;
        this.transactionId = transactionId;
        this.amount = amount;
        this.createdAt = now;
    }

    Long getPaymentId() {
        return paymentId;
    }

    Long getTransactionId() {
        return transactionId;
    }

    long getAmount() {
        return amount;
    }
}
