package com.hanchi.admin;

import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    /** 송금 취소는 돈을 받았던 회원의 기록이지만, 보냈던 회원으로 찾아도 나온다. */
    @Query("""
            select new com.hanchi.admin.AuditLogRow(
                l.id, l.action, admin.id, admin.name, target.id, target.name, a.accountNo, t.txNo, l.reason,
                l.createdAt)
            from AuditLog l
            join Member admin on admin.id = l.adminId
            left join Member target on target.id = l.memberId
            left join Account a on a.id = l.accountId
            left join LedgerTransaction t on t.id = l.transactionId
            left join Account sender on sender.id = t.fromAccountId
            where l.id < :cursor and (:memberId is null or l.memberId = :memberId or sender.memberId = :memberId)
              and (:everyone = true or l.memberId is null or l.memberId in :visibleIds)
            order by l.id desc""")
    List<AuditLogRow> findPage(
            Long memberId, boolean everyone, Collection<Long> visibleIds, long cursor, Limit limit);
}
