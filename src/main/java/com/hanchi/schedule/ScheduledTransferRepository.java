package com.hanchi.schedule;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface ScheduledTransferRepository extends JpaRepository<ScheduledTransfer, Long> {

    int countByFromAccountIdAndStatus(Long fromAccountId, ScheduleStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ScheduledTransfer s where s.id = :id")
    Optional<ScheduledTransfer> findByIdForUpdate(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ScheduledTransfer s where s.id = :id and s.memberId = :memberId")
    Optional<ScheduledTransfer> findOwnedForUpdate(Long id, Long memberId);

    @Query("""
            select new com.hanchi.schedule.DueTransfer(s.id, s.memberId, f.accountNo, t.accountNo, s.amount,
                s.memo, s.nextRunAt, s.nextAttemptAt)
            from ScheduledTransfer s
            join Account f on f.id = s.fromAccountId
            join Account t on t.id = s.toAccountId
            where s.status = com.hanchi.schedule.ScheduleStatus.ACTIVE and s.nextAttemptAt <= :now
            order by s.nextAttemptAt, s.id""")
    List<DueTransfer> findDue(LocalDateTime now);

    @Query("""
            select new com.hanchi.schedule.ScheduleRow(s.id, f.accountNo, t.accountNo, m.name, s.amount, s.memo,
                s.repeatType, s.firstRunAt, s.nextRunAt, s.nextAttemptAt, s.lastFailure)
            from ScheduledTransfer s
            join Account f on f.id = s.fromAccountId
            join Account t on t.id = s.toAccountId
            join Member m on m.id = t.memberId
            where s.memberId = :memberId and s.status = com.hanchi.schedule.ScheduleStatus.ACTIVE
            order by s.nextRunAt, s.id""")
    List<ScheduleRow> findActive(Long memberId);
}
