package com.hanchi.ledger;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, Long> {

    Optional<LedgerTransaction> findByTxNo(String txNo);

    boolean existsByOriginalTxId(Long originalTxId);

    /** 그날 보낸 금액. 수수료는 빼고, 나중에 취소한 송금은 그대로 포함한다. */
    @Query("""
            select coalesce(sum(t.amount), 0) from LedgerTransaction t
            where t.fromAccountId = :accountId and t.businessDate = :businessDate
              and t.type = com.hanchi.ledger.TransactionType.TRANSFER""")
    long sumTransferred(Long accountId, LocalDate businessDate);
}
