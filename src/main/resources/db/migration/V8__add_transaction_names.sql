-- 거래 당시 이름. 나중에 이름을 바꿔도 지난 거래 내역은 그대로 보여준다. 시스템 계좌는 NULL이다.
ALTER TABLE ledger_transaction
    ADD from_name VARCHAR(50) NULL,
    ADD to_name   VARCHAR(50) NULL;

-- 이름을 바꿀 수 없던 때의 거래라, 지금 이름이 곧 거래 당시 이름이다.
UPDATE ledger_transaction t
    JOIN account f ON f.id = t.from_account_id
    LEFT JOIN member fm ON fm.id = f.member_id
    JOIN account r ON r.id = t.to_account_id
    LEFT JOIN member rm ON rm.id = r.member_id
SET t.from_name = fm.name,
    t.to_name   = rm.name;
