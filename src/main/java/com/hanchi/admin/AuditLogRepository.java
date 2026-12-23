package com.hanchi.admin;

import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    @Query("""
            select new com.hanchi.admin.AuditLogRow(
                l.id, l.action, admin.id, admin.name, target.id, target.name, a.accountNo, l.reason, l.createdAt)
            from AuditLog l
            join Member admin on admin.id = l.adminId
            left join Member target on target.id = l.memberId
            left join Account a on a.id = l.accountId
            where l.id < :cursor and (:memberId is null or l.memberId = :memberId)
            order by l.id desc""")
    List<AuditLogRow> findPage(Long memberId, long cursor, Limit limit);
}
