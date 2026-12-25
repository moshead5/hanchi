-- 체크카드 결제. 가맹점 서버가 카드번호로 결제를 요청하고, 돈은 회원 계좌에서 판매 대금 보관 계좌로 간다.

-- 계좌마다 카드 한 장. 재발급하면 번호만 바뀌고, 결제와 환불은 카드가 아니라 계좌를 가리키므로 영향이 없다.
CREATE TABLE payment_card (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    account_id BIGINT      NOT NULL,
    card_no    CHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status     VARCHAR(10) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_card_account (account_id),
    UNIQUE KEY uk_card_no (card_no),
    CONSTRAINT fk_card_account FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT ck_card_status CHECK (status IN ('ACTIVE', 'FROZEN'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- sales_account_id는 가맹점마다 하나씩 있는 SYSTEM_SALES 계좌, payout_account_id는 대금을 지급받을 회원 계좌다.
CREATE TABLE merchant (
    id                BIGINT      NOT NULL AUTO_INCREMENT,
    name              VARCHAR(50) NOT NULL,
    api_key_hash      CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    sales_account_id  BIGINT      NOT NULL,
    payout_account_id BIGINT      NOT NULL,
    created_at        DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_merchant_key (api_key_hash),
    UNIQUE KEY uk_merchant_sales (sales_account_id),
    CONSTRAINT fk_merchant_sales FOREIGN KEY (sales_account_id) REFERENCES account (id),
    CONSTRAINT fk_merchant_payout FOREIGN KEY (payout_account_id) REFERENCES account (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 주문 하나의 결과. 멱등키와 달리 지우지 않는다. 환불과 조회는 며칠 뒤에도 온다.
-- 승인, 거절, 막기 중 먼저 저장한 것이 이긴다. uk_payment_order가 마지막으로 막는다.
CREATE TABLE payment (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    merchant_id     BIGINT      NOT NULL,
    order_id        VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status          VARCHAR(10) NOT NULL,
    request_hash    CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    reason          VARCHAR(40) NULL,
    account_id      BIGINT      NULL,
    transaction_id  BIGINT      NULL,
    amount          BIGINT      NOT NULL,
    refunded_amount BIGINT      NOT NULL,
    created_at      DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_payment_order (merchant_id, order_id),
    UNIQUE KEY uk_payment_transaction (transaction_id),
    CONSTRAINT fk_payment_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (id),
    CONSTRAINT fk_payment_account FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT fk_payment_transaction FOREIGN KEY (transaction_id) REFERENCES ledger_transaction (id),
    CONSTRAINT ck_payment_status CHECK (status IN ('APPROVED', 'DECLINED', 'BLOCKED')),
    CONSTRAINT ck_payment_result CHECK ((status = 'APPROVED') = (transaction_id IS NOT NULL)),
    CONSTRAINT ck_payment_refunded CHECK (refunded_amount BETWEEN 0 AND amount)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE payment_refund (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    merchant_id    BIGINT      NOT NULL,
    refund_key     VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    payment_id     BIGINT      NOT NULL,
    transaction_id BIGINT      NOT NULL,
    amount         BIGINT      NOT NULL,
    created_at     DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_refund_key (merchant_id, refund_key),
    UNIQUE KEY uk_refund_transaction (transaction_id),
    INDEX ix_refund_payment (payment_id),
    CONSTRAINT fk_refund_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (id),
    CONSTRAINT fk_refund_payment FOREIGN KEY (payment_id) REFERENCES payment (id),
    CONSTRAINT fk_refund_transaction FOREIGN KEY (transaction_id) REFERENCES ledger_transaction (id),
    CONSTRAINT ck_refund_amount CHECK (amount > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

ALTER TABLE daily_settlement
    ADD payment_amount BIGINT NOT NULL DEFAULT 0 AFTER reversal_amount,
    ADD refund_amount  BIGINT NOT NULL DEFAULT 0 AFTER payment_amount;
