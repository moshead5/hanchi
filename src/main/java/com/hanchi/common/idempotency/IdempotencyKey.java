package com.hanchi.common.idempotency;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.LocalDateTime;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 성공한 요청의 멱등키와 최초 응답. 거절된 요청은 남기지 않는다. */
@Entity
@Immutable
class IdempotencyKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long memberId;

    @Column(nullable = false)
    private String idemKey;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 64)
    private String requestHash;

    private Long transactionId;

    @JdbcTypeCode(SqlTypes.JSON)
    private String responseBody;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    protected IdempotencyKey() {
    }

    IdempotencyKey(IdempotentRequest request, Long transactionId, String responseBody, LocalDateTime now) {
        this.memberId = request.memberId();
        this.idemKey = request.key();
        this.requestHash = request.hash();
        this.transactionId = transactionId;
        this.responseBody = responseBody;
        this.createdAt = now;
    }

    String getRequestHash() {
        return requestHash;
    }

    String getResponseBody() {
        return responseBody;
    }
}
