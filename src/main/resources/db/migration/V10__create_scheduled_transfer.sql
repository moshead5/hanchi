-- 예약 송금과 자동이체. 등록한 뒤에는 금액이나 받는 계좌를 바꾸지 않는다. 바꾸려면 취소하고 다시 등록한다.
CREATE TABLE scheduled_transfer (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    member_id       BIGINT      NOT NULL,
    from_account_id BIGINT      NOT NULL,
    to_account_id   BIGINT      NOT NULL,
    amount          BIGINT      NOT NULL,
    memo            VARCHAR(50) NULL,
    repeat_type     VARCHAR(10) NOT NULL,
    status          VARCHAR(10) NOT NULL,
    first_run_at    DATETIME(6) NOT NULL,
    next_run_at     DATETIME(6) NOT NULL,
    -- 잔액이 부족하면 next_run_at은 그대로 두고 이 시각만 미뤄 다시 시도한다.
    next_attempt_at DATETIME(6) NOT NULL,
    retry_until     DATETIME(6) NULL,
    last_failure    VARCHAR(40) NULL,
    created_at      DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX ix_schedule_due (status, next_attempt_at, id),
    INDEX ix_schedule_member (member_id, status),
    INDEX ix_schedule_from (from_account_id, status),
    CONSTRAINT fk_schedule_member FOREIGN KEY (member_id) REFERENCES member (id),
    CONSTRAINT fk_schedule_from FOREIGN KEY (from_account_id) REFERENCES account (id),
    CONSTRAINT fk_schedule_to FOREIGN KEY (to_account_id) REFERENCES account (id),
    CONSTRAINT ck_schedule_amount CHECK (amount > 0),
    CONSTRAINT ck_schedule_repeat CHECK (repeat_type IN ('ONCE', 'MONTHLY')),
    CONSTRAINT ck_schedule_status CHECK (status IN ('ACTIVE', 'ENDED', 'CANCELED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 한 회차의 최종 결과. uk_run_occurrence가 같은 회차를 두 번 보내지 못하게 마지막으로 막는다.
CREATE TABLE scheduled_transfer_run (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    schedule_id    BIGINT      NOT NULL,
    scheduled_at   DATETIME(6) NOT NULL,
    transaction_id BIGINT      NULL,
    failure        VARCHAR(40) NULL,
    finished_at    DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_run_occurrence (schedule_id, scheduled_at),
    UNIQUE KEY uk_run_transaction (transaction_id),
    CONSTRAINT fk_run_schedule FOREIGN KEY (schedule_id) REFERENCES scheduled_transfer (id),
    CONSTRAINT fk_run_transaction FOREIGN KEY (transaction_id) REFERENCES ledger_transaction (id),
    CONSTRAINT ck_run_result CHECK ((transaction_id IS NULL) = (failure IS NOT NULL))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
