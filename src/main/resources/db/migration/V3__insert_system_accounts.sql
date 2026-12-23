-- 시스템 계좌는 소유자, 실시간 잔액, 한도가 없다. 잔액은 정산 배치가 원장에서 계산한다.
INSERT INTO account (member_id, account_no, type, status, balance, daily_limit, created_at)
VALUES (NULL, '000000000001', 'SYSTEM_CASH', 'ACTIVE', NULL, NULL, '2026-12-23 00:00:00'),
       (NULL, '000000000002', 'SYSTEM_FEE', 'ACTIVE', NULL, NULL, '2026-12-23 00:00:00');
