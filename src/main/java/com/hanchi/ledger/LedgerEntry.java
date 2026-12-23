package com.hanchi.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 원장 분개. 추가만 하고, 정정이 필요하면 반대 분개를 새로 쌓는다. */
@Entity
@Immutable
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long transactionId;

    @Column(nullable = false)
    private Long accountId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private EntrySide side;

    @Column(nullable = false)
    private long amount;

    /** 반영 직후 잔액. 시스템 계좌는 null */
    private Long balanceAfter;

    @Column(nullable = false)
    private LocalDate businessDate;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    protected LedgerEntry() {
    }

    LedgerEntry(LedgerTransaction transaction, Long accountId, EntrySide side, long amount, Long balanceAfter) {
        this.transactionId = transaction.getId();
        this.accountId = accountId;
        this.side = side;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.businessDate = transaction.getCreatedAt().toLocalDate();
        this.createdAt = transaction.getCreatedAt();
    }
}
