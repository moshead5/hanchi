package com.hanchi.notification;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface NotificationRepository extends JpaRepository<Notification, Long> {

    @Query("""
            select new com.hanchi.notification.NotificationRow(
                n.id, n.type, n.title, n.body, a.accountNo, n.readAt, n.createdAt)
            from Notification n left join Account a on a.id = n.accountId
            where n.memberId = :memberId and n.id < :cursor
            order by n.id desc""")
    List<NotificationRow> findPage(Long memberId, long cursor, Limit limit);

    /** 안 읽은 알림이 많이 쌓인 회원도 빨리 답하도록 limit건까지만 읽는다. */
    @Query("select n.id from Notification n where n.memberId = :memberId and n.readAt is null order by n.id desc")
    List<Long> findUnreadIds(Long memberId, Limit limit);

    @Modifying
    @Query("""
            update Notification n set n.readAt = :now
            where n.memberId = :memberId and n.id in :ids and n.readAt is null""")
    int markRead(Long memberId, Collection<Long> ids, LocalDateTime now);
}
