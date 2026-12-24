package com.hanchi.admin;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 누가, 언제, 누구를, 왜 바꿨는지 남긴다. 상태 변경과 같은 트랜잭션에서 저장하고, 고치거나 지우지 않는다. */
@Entity
@Immutable
@Table(name = "admin_audit_log")
class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long adminId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private AuditAction action;

    /** 계좌를 바꿨으면 계좌 주인, 정산처럼 대상 회원이 없으면 null */
    private Long memberId;

    /** 회원을 바꿨으면 null */
    private Long accountId;

    /** 취소한 송금. 송금 취소가 아니면 null */
    private Long transactionId;

    @Column(nullable = false)
    private String reason;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    protected AuditLog() {
    }

    AuditLog(Long adminId, AuditAction action, Long memberId, Long accountId, Long transactionId, String reason,
            LocalDateTime now) {
        this.adminId = adminId;
        this.action = action;
        this.memberId = memberId;
        this.accountId = accountId;
        this.transactionId = transactionId;
        this.reason = reason;
        this.createdAt = now;
    }
}
