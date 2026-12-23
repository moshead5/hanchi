-- MISMATCH를 다시 검증할 때마다 늘린다. Spring Batch는 같은 값으로 끝난 작업을 다시 실행하지 않는다.
ALTER TABLE daily_settlement
    ADD attempt INT NOT NULL DEFAULT 1;

-- V1 불일치는 계좌가 아니라 거래 단위로 찾는다.
ALTER TABLE reconciliation_diff
    ADD transaction_id BIGINT NULL,
    ADD CONSTRAINT fk_diff_transaction FOREIGN KEY (transaction_id) REFERENCES ledger_transaction (id);

-- 정산 실행처럼 대상 회원이 없는 일도 기록한다.
ALTER TABLE admin_audit_log
    MODIFY member_id BIGINT NULL;
