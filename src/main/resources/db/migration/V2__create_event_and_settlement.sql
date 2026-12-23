CREATE TABLE outbox_event (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    event_id        CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    event_type      VARCHAR(40) NOT NULL,
    transaction_id  BIGINT      NOT NULL,
    payload         JSON        NOT NULL,
    status          VARCHAR(10) NOT NULL,
    retry_count     INT         NOT NULL,
    next_attempt_at DATETIME(6) NOT NULL,
    created_at      DATETIME(6) NOT NULL,
    published_at    DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_outbox_event (event_id),
    INDEX ix_outbox_poll (status, next_attempt_at, id),
    CONSTRAINT fk_outbox_transaction FOREIGN KEY (transaction_id) REFERENCES ledger_transaction (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- event_id는 outbox_event를 가리키지만, 소비자를 분리할 수 있게 FK를 걸지 않는다.
CREATE TABLE notification (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    event_id   CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    member_id  BIGINT       NOT NULL,
    title      VARCHAR(100) NOT NULL,
    body       VARCHAR(255) NOT NULL,
    read_at    DATETIME(6)  NULL,
    created_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_noti_event (event_id, member_id),
    INDEX ix_noti_member (member_id, id),
    CONSTRAINT fk_noti_member FOREIGN KEY (member_id) REFERENCES member (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE daily_settlement (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    business_date   DATE        NOT NULL,
    status          VARCHAR(10) NOT NULL,
    charge_amount   BIGINT      NOT NULL,
    transfer_count  INT         NOT NULL,
    transfer_amount BIGINT      NOT NULL,
    reversal_amount BIGINT      NOT NULL,
    fee_amount      BIGINT      NOT NULL,
    debit_total     BIGINT      NOT NULL,
    credit_total    BIGINT      NOT NULL,
    started_at      DATETIME(6) NOT NULL,
    finished_at     DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_settlement_date (business_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE account_daily_balance (
    business_date DATE   NOT NULL,
    account_id    BIGINT NOT NULL,
    opening       BIGINT NOT NULL,
    debit_total   BIGINT NOT NULL,
    credit_total  BIGINT NOT NULL,
    closing       BIGINT NOT NULL,
    PRIMARY KEY (business_date, account_id),
    CONSTRAINT fk_daily_balance_account FOREIGN KEY (account_id) REFERENCES account (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE reconciliation_diff (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    settlement_id BIGINT       NOT NULL,
    check_type    VARCHAR(20)  NOT NULL,
    account_id    BIGINT       NULL,
    expected      BIGINT       NOT NULL,
    actual        BIGINT       NOT NULL,
    resolution    VARCHAR(255) NULL,
    resolved_at   DATETIME(6)  NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_diff_settlement FOREIGN KEY (settlement_id) REFERENCES daily_settlement (id),
    CONSTRAINT fk_diff_account FOREIGN KEY (account_id) REFERENCES account (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
