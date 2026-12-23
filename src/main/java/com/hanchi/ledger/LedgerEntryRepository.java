package com.hanchi.ledger;

import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    @Query("""
            select new com.hanchi.ledger.EntryRow(
                e.id, t.txNo, t.type, e.side, e.amount, t.fee, e.balanceAfter, t.memo,
                case when t.fromAccountId = e.accountId then t.toName else t.fromName end,
                case when reversal.id is null then false else true end, e.createdAt)
            from LedgerEntry e
            join LedgerTransaction t on t.id = e.transactionId
            left join LedgerTransaction reversal on reversal.originalTxId = t.id
            where e.accountId = :accountId and e.id < :cursor
            order by e.id desc""")
    List<EntryRow> findPage(Long accountId, long cursor, Limit limit);
}
