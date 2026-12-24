package com.hanchi.notification;

import com.hanchi.common.config.TimeConfig;
import java.time.Clock;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class NotificationService {

    static final int MAX_UNREAD = 100;

    private final NotificationRepository repository;
    private final Clock clock;

    NotificationService(NotificationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** 다음 페이지가 있는지 알기 위해 한 건 더 읽는다. */
    @Transactional(readOnly = true)
    public NotificationListResponse list(Long memberId, Long cursor, int size) {
        List<NotificationRow> rows = repository.findPage(
                memberId, cursor == null ? Long.MAX_VALUE : cursor, Limit.of(size + 1));

        boolean hasNext = rows.size() > size;
        List<NotificationResponse> notifications =
                rows.stream().limit(size).map(NotificationResponse::from).toList();
        return new NotificationListResponse(
                notifications, hasNext ? notifications.getLast().notificationId() : null, hasNext);
    }

    @Transactional(readOnly = true)
    public UnreadResponse unread(Long memberId) {
        List<Long> ids = repository.findUnreadIds(memberId, Limit.of(MAX_UNREAD));
        return new UnreadResponse(ids.size(), ids.isEmpty() ? null : ids.getFirst());
    }

    /**
     * "이 번호까지 모두 읽음"으로 받지 않는다. 계좌가 여러 개면 번호가 작은 알림이 더 늦게 저장될 수 있어,
     * 회원이 보지 못한 알림까지 읽음이 되기 때문이다.
     */
    @Transactional
    public void markRead(Long memberId, List<Long> ids) {
        repository.markRead(memberId, ids, TimeConfig.now(clock));
    }
}
