package com.hanchi.schedule;

import com.hanchi.common.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.LocalDateTime;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 한 회차의 최종 결과. 보냈으면 transactionId, 못 보냈으면 failure만 있다. */
@Entity
@Immutable
class ScheduledTransferRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long scheduleId;

    @Column(nullable = false)
    private LocalDateTime scheduledAt;

    private Long transactionId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private ErrorCode failure;

    @Column(nullable = false)
    private LocalDateTime finishedAt;

    protected ScheduledTransferRun() {
    }

    private ScheduledTransferRun(ScheduledTransfer schedule, Long transactionId, ErrorCode failure,
            LocalDateTime now) {
        this.scheduleId = schedule.getId();
        this.scheduledAt = schedule.getNextRunAt();
        this.transactionId = transactionId;
        this.failure = failure;
        this.finishedAt = now;
    }

    static ScheduledTransferRun sent(ScheduledTransfer schedule, Long transactionId, LocalDateTime now) {
        return new ScheduledTransferRun(schedule, transactionId, null, now);
    }

    static ScheduledTransferRun failed(ScheduledTransfer schedule, ErrorCode failure, LocalDateTime now) {
        return new ScheduledTransferRun(schedule, null, failure, now);
    }
}
