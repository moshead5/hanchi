package com.hanchi.ledger;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, Long> {

    /** 거래번호 열은 ASCII라서 한글이 섞인 값으로 조회하면 DB 오류가 난다. 형식이 다르면 없는 거래로 본다. */
    default Optional<LedgerTransaction> findByTxNo(String txNo) {
        return Ulid.isValid(txNo) ? findOneByTxNo(txNo) : Optional.empty();
    }

    Optional<LedgerTransaction> findOneByTxNo(String txNo);

    boolean existsByOriginalTxId(Long originalTxId);

    /** 그날 보내거나 결제한 금액. 나중에 취소한 송금과 환불받은 결제는 그대로 포함한다. */
    @Query("""
            select coalesce(sum(t.amount), 0) from LedgerTransaction t
            where t.fromAccountId = :accountId and t.businessDate = :businessDate
              and t.type in (com.hanchi.ledger.TransactionType.TRANSFER, com.hanchi.ledger.TransactionType.PAYMENT)""")
    long sumSpent(Long accountId, LocalDate businessDate);
}
