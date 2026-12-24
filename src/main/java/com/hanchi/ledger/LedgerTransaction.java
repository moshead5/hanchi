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

/** 성공한 거래. 추가만 하고 수정하거나 삭제하지 않는다. */
@Entity
@Immutable
public class LedgerTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 26)
    private String txNo;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private TransactionType type;

    @Column(nullable = false)
    private Long fromAccountId;

    @Column(nullable = false)
    private Long toAccountId;

    /** 거래 당시 이름. 시스템 계좌는 null */
    @Column(length = 50)
    private String fromName;

    /** 거래 당시 이름. 시스템 계좌는 null */
    @Column(length = 50)
    private String toName;

    @Column(nullable = false)
    private long amount;

    /** 지금 하는 송금은 항상 0이다. 수수료가 있던 때의 송금과, 그 송금을 취소한 거래에만 값이 있다. */
    @Column(nullable = false)
    private long fee;

    private String memo;

    /** 취소한 원래 송금. 취소 거래가 아니면 null */
    private Long originalTxId;

    @Column(nullable = false)
    private LocalDate businessDate;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    protected LedgerTransaction() {
    }

    LedgerTransaction(String txNo, TransactionType type, Long fromAccountId, String fromName,
            Long toAccountId, String toName, long amount, String memo, LocalDateTime now) {
        this(txNo, type, fromAccountId, fromName, toAccountId, toName, amount, 0, memo, null, now);
    }

    LedgerTransaction(String txNo, TransactionType type, Long fromAccountId, String fromName,
            Long toAccountId, String toName, long amount, long fee, String memo, Long originalTxId,
            LocalDateTime now) {
        this.txNo = txNo;
        this.type = type;
        this.fromAccountId = fromAccountId;
        this.fromName = fromName;
        this.toAccountId = toAccountId;
        this.toName = toName;
        this.amount = amount;
        this.fee = fee;
        this.memo = memo;
        this.originalTxId = originalTxId;
        this.businessDate = now.toLocalDate();
        this.createdAt = now;
    }

    public Long getId() {
        return id;
    }

    public String getTxNo() {
        return txNo;
    }

    public TransactionType getType() {
        return type;
    }

    public Long getFromAccountId() {
        return fromAccountId;
    }

    public Long getToAccountId() {
        return toAccountId;
    }

    public String getFromName() {
        return fromName;
    }

    public String getToName() {
        return toName;
    }

    public long getAmount() {
        return amount;
    }

    public long getFee() {
        return fee;
    }

    public String getMemo() {
        return memo;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
