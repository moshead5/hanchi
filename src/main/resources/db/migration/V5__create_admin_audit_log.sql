-- 관리자가 회원과 계좌의 상태를 바꾼 기록. 추가만 하고 수정하거나 지우지 않는다.
CREATE TABLE admin_audit_log (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    admin_id   BIGINT       NOT NULL,
    action     VARCHAR(20)  NOT NULL,
    member_id  BIGINT       NOT NULL,
    account_id BIGINT       NULL,
    reason     VARCHAR(200) NOT NULL,
    created_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    INDEX ix_audit_member (member_id, id),
    CONSTRAINT fk_audit_admin FOREIGN KEY (admin_id) REFERENCES member (id),
    CONSTRAINT fk_audit_member FOREIGN KEY (member_id) REFERENCES member (id),
    CONSTRAINT fk_audit_account FOREIGN KEY (account_id) REFERENCES account (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
