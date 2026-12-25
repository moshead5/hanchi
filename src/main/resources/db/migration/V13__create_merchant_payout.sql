-- 결제 대금을 가맹점의 계좌로 지급한 기록. 정산한 날마다 한 번만 지급한다.
CREATE TABLE merchant_payout (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    merchant_id    BIGINT      NOT NULL,
    business_date  DATE        NOT NULL,
    transaction_id BIGINT      NOT NULL,
    amount         BIGINT      NOT NULL,
    created_at     DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_payout_date (merchant_id, business_date),
    UNIQUE KEY uk_payout_transaction (transaction_id),
    CONSTRAINT fk_payout_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (id),
    CONSTRAINT fk_payout_transaction FOREIGN KEY (transaction_id) REFERENCES ledger_transaction (id),
    CONSTRAINT ck_payout_amount CHECK (amount > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

ALTER TABLE daily_settlement
    ADD payout_amount BIGINT NOT NULL DEFAULT 0 AFTER refund_amount;
