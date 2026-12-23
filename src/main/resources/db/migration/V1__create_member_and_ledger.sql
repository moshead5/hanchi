-- 시각은 모두 KST로 저장한다.
-- 해시, 토큰, 키처럼 대소문자를 구분해야 하는 컬럼은 *_bin 콜레이션을 쓴다.

CREATE TABLE member (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    email         VARCHAR(100) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    name          VARCHAR(50)  NOT NULL,
    role          VARCHAR(10)  NOT NULL,
    status        VARCHAR(10)  NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_member_email (email),
    CONSTRAINT ck_member_role CHECK (role IN ('USER', 'ADMIN'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE refresh_token (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    member_id  BIGINT      NOT NULL,
    token_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_refresh_token_hash (token_hash),
    CONSTRAINT fk_refresh_token_member FOREIGN KEY (member_id) REFERENCES member (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE account (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    member_id   BIGINT      NULL,
    account_no  CHAR(12)    NOT NULL,
    type        VARCHAR(12) NOT NULL,
    status      VARCHAR(10) NOT NULL,
    balance     BIGINT      NULL,
    daily_limit BIGINT      NULL,
    created_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_account_no (account_no),
    INDEX ix_account_member (member_id),
    CONSTRAINT fk_account_member FOREIGN KEY (member_id) REFERENCES member (id),
    CONSTRAINT ck_account_balance CHECK (balance >= 0),
    CONSTRAINT ck_account_owner CHECK (
        (type = 'USER') = (member_id IS NOT NULL) AND (type = 'USER') = (balance IS NOT NULL))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE ledger_transaction (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    tx_no           CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    type            VARCHAR(10) NOT NULL,
    from_account_id BIGINT      NOT NULL,
    to_account_id   BIGINT      NOT NULL,
    amount          BIGINT      NOT NULL,
    fee             BIGINT      NOT NULL,
    memo            VARCHAR(50) NULL,
    original_tx_id  BIGINT      NULL,
    business_date   DATE        NOT NULL,
    created_at      DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tx_no (tx_no),
    UNIQUE KEY uk_tx_original (original_tx_id),
    INDEX ix_tx_from_date (from_account_id, business_date),
    INDEX ix_tx_date (business_date),
    CONSTRAINT fk_tx_from_account FOREIGN KEY (from_account_id) REFERENCES account (id),
    CONSTRAINT fk_tx_to_account FOREIGN KEY (to_account_id) REFERENCES account (id),
    CONSTRAINT fk_tx_original FOREIGN KEY (original_tx_id) REFERENCES ledger_transaction (id),
    CONSTRAINT ck_tx_amount CHECK (amount > 0 AND fee >= 0),
    CONSTRAINT ck_tx_reversal CHECK ((type = 'REVERSAL') = (original_tx_id IS NOT NULL))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE ledger_entry (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    transaction_id BIGINT      NOT NULL,
    account_id     BIGINT      NOT NULL,
    side           VARCHAR(6)  NOT NULL,
    amount         BIGINT      NOT NULL,
    balance_after  BIGINT      NULL,
    business_date  DATE        NOT NULL,
    created_at     DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX ix_entry_account (account_id, id),
    INDEX ix_entry_date (business_date, account_id, id),
    CONSTRAINT fk_entry_transaction FOREIGN KEY (transaction_id) REFERENCES ledger_transaction (id),
    CONSTRAINT fk_entry_account FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT ck_entry_side CHECK (side IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_entry_amount CHECK (amount > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE idempotency_key (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    member_id      BIGINT      NOT NULL,
    idem_key       VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    request_hash   CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    transaction_id BIGINT      NULL,
    response_body  JSON        NULL,
    created_at     DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_idem (member_id, idem_key),
    INDEX ix_idem_created (created_at),
    CONSTRAINT fk_idem_member FOREIGN KEY (member_id) REFERENCES member (id),
    CONSTRAINT fk_idem_transaction FOREIGN KEY (transaction_id) REFERENCES ledger_transaction (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
