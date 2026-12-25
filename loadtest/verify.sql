-- 돈이 맞는지 원장 전체를 대조한다. '문제'가 모두 0이어야 한다. 부하를 준 뒤와 백업을 복구한 뒤에 쓴다.
-- 수수료는 없앴지만, 수수료가 있던 때의 송금과 그 송금을 취소한 거래에는 남아 있다.
SELECT '거래마다 보낸 금액 = 받은 금액 = 거래 금액 + 수수료' AS 검사, COUNT(*) AS 문제
FROM (SELECT t.id
      FROM ledger_transaction t LEFT JOIN ledger_entry e ON e.transaction_id = t.id
      GROUP BY t.id, t.amount, t.fee
      HAVING COALESCE(SUM(IF(e.side = 'DEBIT', e.amount, 0)), 0) <> t.amount + t.fee
          OR COALESCE(SUM(IF(e.side = 'CREDIT', e.amount, 0)), 0) <> t.amount + t.fee) broken
UNION ALL
SELECT '계좌 잔액 = 거래 장부 합계', COUNT(*)
FROM (SELECT a.id
      FROM account a LEFT JOIN ledger_entry e ON e.account_id = a.id
      WHERE a.type = 'USER'
      GROUP BY a.id, a.balance
      HAVING a.balance <> COALESCE(SUM(IF(e.side = 'CREDIT', e.amount, -e.amount)), 0)) broken
UNION ALL
SELECT '계좌 잔액 = 마지막 거래 후 잔액', COUNT(*)
FROM account a
WHERE a.type = 'USER' AND a.balance <> COALESCE(
    (SELECT e.balance_after FROM ledger_entry e WHERE e.account_id = a.id ORDER BY e.id DESC LIMIT 1), 0)
UNION ALL
SELECT '전체 충전액 = 전체 잔액 + 남은 수수료 + 지급 전 결제 대금', IF(
    (SELECT COALESCE(SUM(amount), 0) FROM ledger_transaction WHERE type = 'CHARGE')
        = (SELECT COALESCE(SUM(balance), 0) FROM account WHERE type = 'USER')
        + (SELECT COALESCE(SUM(IF(e.side = 'CREDIT', e.amount, -e.amount)), 0)
           FROM ledger_entry e JOIN account a ON a.id = e.account_id WHERE a.type IN ('SYSTEM_FEE', 'SYSTEM_SALES')), 0, 1);

SELECT COUNT(*) AS 저장된_송금 FROM ledger_transaction WHERE type = 'TRANSFER';
