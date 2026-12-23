package com.hanchi.ledger;

import java.time.LocalDateTime;

record EntryRow(Long entryId, String txNo, TransactionType txType, EntrySide side, long amount, long fee,
        Long balanceAfter, String memo, String counterpartyName, boolean reversed, LocalDateTime createdAt) {
}
