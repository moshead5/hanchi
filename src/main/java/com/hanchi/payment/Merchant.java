package com.hanchi.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 체크카드 결제를 받는 가게. 비밀 키는 해시만 저장한다. */
@Entity
class Merchant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String name;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 64)
    private String apiKeyHash;

    @Column(nullable = false, updatable = false)
    private Long salesAccountId;

    @Column(nullable = false, updatable = false)
    private Long payoutAccountId;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Merchant() {
    }

    Merchant(String name, String apiKeyHash, Long salesAccountId, Long payoutAccountId, LocalDateTime now) {
        this.name = name;
        this.apiKeyHash = apiKeyHash;
        this.salesAccountId = salesAccountId;
        this.payoutAccountId = payoutAccountId;
        this.createdAt = now;
    }

    void changeKey(String apiKeyHash) {
        this.apiKeyHash = apiKeyHash;
    }

    Long getId() {
        return id;
    }

    String getName() {
        return name;
    }

    Long getSalesAccountId() {
        return salesAccountId;
    }

    Long getPayoutAccountId() {
        return payoutAccountId;
    }

    LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
