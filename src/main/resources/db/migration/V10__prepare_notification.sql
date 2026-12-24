-- 알림의 종류와 관련 계좌. 계좌는 알림을 만드는 쪽이 이미 잠갔거나 확인했고 지우는 일이 없어 FK를 걸지 않는다.
-- FK를 걸면 송금할 때마다 쓰는 인덱스가 하나 더 늘어난다.
ALTER TABLE notification
    ADD type       VARCHAR(30) NOT NULL AFTER event_id,
    ADD account_id BIGINT      NULL AFTER member_id,
    -- 안 읽은 수를 자주 세므로, 읽은 알림이 쌓여도 느려지지 않게 한다.
    ADD INDEX ix_noti_unread (member_id, read_at);
