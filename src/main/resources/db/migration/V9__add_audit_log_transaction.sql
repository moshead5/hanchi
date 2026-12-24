-- 송금을 취소한 기록에 어느 거래인지 남긴다. 취소한 원래 거래를 가리킨다.
ALTER TABLE admin_audit_log
    ADD transaction_id BIGINT NULL,
    ADD CONSTRAINT fk_audit_transaction FOREIGN KEY (transaction_id) REFERENCES ledger_transaction (id);
