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
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 예약 송금(ONCE)과 자동이체(MONTHLY). nextRunAt이 지금 처리할 회차이고, 회차가 끝나면 다음 달로 넘어간다.
 * 상태를 바꾸려면 {@link ScheduledTransferRepository#findByIdForUpdate}로 잠그고 읽어야 한다.
 */
@Entity
class ScheduledTransfer {

    /** 그날 안에 돈을 채우거나 한도를 올리면 풀리는 이유. 나머지는 다시 해도 같으므로 바로 실패로 끝낸다. */
    private static final Set<ErrorCode> RETRYABLE =
            Set.of(ErrorCode.INSUFFICIENT_BALANCE, ErrorCode.DAILY_LIMIT_EXCEEDED);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long memberId;

    @Column(nullable = false, updatable = false)
    private Long fromAccountId;

    @Column(nullable = false, updatable = false)
    private Long toAccountId;

    @Column(nullable = false, updatable = false)
    private long amount;

    @Column(updatable = false)
    private String memo;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, updatable = false)
    private RepeatType repeatType;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private ScheduleStatus status;

    @Column(nullable = false, updatable = false)
    private LocalDateTime firstRunAt;

    @Column(nullable = false)
    private LocalDateTime nextRunAt;

    @Column(nullable = false)
    private LocalDateTime nextAttemptAt;

    /** 이 회차를 다시 시도할 수 있는 기한. 아직 실패하지 않았으면 null */
    private LocalDateTime retryUntil;

    /** 다시 시도하기를 기다리는 이유. 기다리는 중이 아니면 null */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private ErrorCode lastFailure;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected ScheduledTransfer() {
    }

    ScheduledTransfer(Long memberId, Long fromAccountId, Long toAccountId, long amount, String memo,
            RepeatType repeatType, LocalDateTime firstRunAt, LocalDateTime now) {
        this.memberId = memberId;
        this.fromAccountId = fromAccountId;
        this.toAccountId = toAccountId;
        this.amount = amount;
        this.memo = memo;
        this.repeatType = repeatType;
        this.status = ScheduleStatus.ACTIVE;
        this.firstRunAt = firstRunAt;
        this.nextRunAt = firstRunAt;
        this.nextAttemptAt = firstRunAt;
        this.createdAt = now;
    }

    /** 목록을 읽은 뒤 취소됐거나 다른 곳에서 먼저 처리했으면 false */
    boolean isWaitingFor(DueTransfer due) {
        return status == ScheduleStatus.ACTIVE
                && nextRunAt.equals(due.scheduledAt()) && nextAttemptAt.equals(due.attemptAt());
    }

    /** 이번 회차를 끝낸다. 31일에 보내는 자동이체는 31일이 없는 달에는 말일에 보내고, 다음 달에는 다시 31일에 보낸다. */
    void finishOccurrence() {
        retryUntil = null;
        lastFailure = null;
        if (repeatType == RepeatType.ONCE) {
            status = ScheduleStatus.ENDED;
            return;
        }
        long months = ChronoUnit.MONTHS.between(YearMonth.from(firstRunAt), YearMonth.from(nextRunAt));
        nextRunAt = firstRunAt.plusMonths(months + 1);
        nextAttemptAt = nextRunAt;
    }

    /**
     * 처음 실패한 날의 자정 전까지 매시 정각에 다시 시도하게 미룬다.
     *
     * @return 더 시도할 수 없으면 false
     */
    boolean postpone(ErrorCode reason, LocalDateTime now) {
        if (!RETRYABLE.contains(reason)) {
            return false;
        }
        if (retryUntil == null) {
            retryUntil = now.toLocalDate().plusDays(1).atStartOfDay();
        }
        LocalDateTime next = now.truncatedTo(ChronoUnit.HOURS).plusHours(1);
        if (!next.isBefore(retryUntil)) {
            return false;
        }
        nextAttemptAt = next;
        lastFailure = reason;
        return true;
    }

    /** 이번 회차가 이미 한 번 이상 미뤄졌으면 true */
    boolean isPostponed() {
        return retryUntil != null;
    }

    void cancel() {
        status = ScheduleStatus.CANCELED;
    }

    Long getId() {
        return id;
    }

    Long getMemberId() {
        return memberId;
    }

    Long getFromAccountId() {
        return fromAccountId;
    }

    RepeatType getRepeatType() {
        return repeatType;
    }

    ScheduleStatus getStatus() {
        return status;
    }

    LocalDateTime getNextRunAt() {
        return nextRunAt;
    }

    LocalDateTime getNextAttemptAt() {
        return nextAttemptAt;
    }
}
