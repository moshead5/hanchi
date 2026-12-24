package com.hanchi.schedule;

import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface ScheduledTransferRunRepository extends JpaRepository<ScheduledTransferRun, Long> {

    @Query("""
            select new com.hanchi.schedule.RunRow(r.id, f.accountNo, t.accountNo, m.name, s.amount, s.memo,
                s.repeatType, r.scheduledAt, r.finishedAt, tx.txNo, r.failure)
            from ScheduledTransferRun r
            join ScheduledTransfer s on s.id = r.scheduleId
            join Account f on f.id = s.fromAccountId
            join Account t on t.id = s.toAccountId
            join Member m on m.id = t.memberId
            left join LedgerTransaction tx on tx.id = r.transactionId
            where s.memberId = :memberId
            order by r.id desc""")
    List<RunRow> findRecent(Long memberId, Limit limit);
}
