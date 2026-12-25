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

/** 계좌에 딸린 체크카드. 바꾸려면 계좌를 먼저 잠가야 결제와 차례가 정해진다. */
@Entity
class PaymentCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long accountId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 16)
    private String cardNo;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private CardStatus status;

    /** 지금 번호를 발급한 시각 */
    @Column(nullable = false)
    private LocalDateTime createdAt;

    protected PaymentCard() {
    }

    PaymentCard(Long accountId, String cardNo, LocalDateTime now) {
        this.accountId = accountId;
        reissue(cardNo, now);
    }

    void reissue(String cardNo, LocalDateTime now) {
        this.cardNo = cardNo;
        this.status = CardStatus.ACTIVE;
        this.createdAt = now;
    }

    void changeStatus(CardStatus status) {
        this.status = status;
    }

    Long getAccountId() {
        return accountId;
    }

    String getCardNo() {
        return cardNo;
    }

    CardStatus getStatus() {
        return status;
    }

    LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
