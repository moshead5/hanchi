package com.hanchi.ledger;

import com.hanchi.account.Account;
import com.hanchi.account.AccountRepository;
import com.hanchi.account.AccountType;
import com.hanchi.common.config.TimeConfig;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 잔액 변경과 분개 기록을 항상 함께 한다. 잔액을 바꾸는 코드는 여기에만 둔다.
 * 넘겨받는 계좌는 이미 잠겨 있어야 하고, now는 락을 얻은 뒤의 시각이어야 한다.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class Ledger {

    private final AccountRepository accountRepository;
    private final LedgerTransactionRepository transactionRepository;
    private final LedgerEntryRepository entryRepository;

    Ledger(AccountRepository accountRepository, LedgerTransactionRepository transactionRepository,
            LedgerEntryRepository entryRepository) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.entryRepository = entryRepository;
    }

    /** SYSTEM_CASH 차변, 회원 계좌 대변 */
    public LedgerTransaction charge(Account account, long amount, LocalDateTime now) {
        Long cashId = accountRepository.findIdByType(AccountType.SYSTEM_CASH);
        LedgerTransaction transaction = transactionRepository.save(new LedgerTransaction(
                txNo(now), TransactionType.CHARGE, cashId, account.getId(), amount, 0, null, now));

        account.deposit(amount);
        entryRepository.saveAll(List.of(
                new LedgerEntry(transaction, cashId, EntrySide.DEBIT, amount, null),
                new LedgerEntry(transaction, account.getId(), EntrySide.CREDIT, amount, account.getBalance())));
        return transaction;
    }

    /** 보내는 회원 차변(금액+수수료), 받는 회원 대변, SYSTEM_FEE 대변 */
    public LedgerTransaction transfer(
            Account from, Account to, long amount, long fee, String memo, LocalDateTime now) {
        LedgerTransaction transaction = transactionRepository.save(new LedgerTransaction(
                txNo(now), TransactionType.TRANSFER, from.getId(), to.getId(), amount, fee, memo, now));

        from.withdraw(amount + fee);
        to.deposit(amount);
        List<LedgerEntry> entries = new ArrayList<>();
        entries.add(new LedgerEntry(transaction, from.getId(), EntrySide.DEBIT, amount + fee, from.getBalance()));
        entries.add(new LedgerEntry(transaction, to.getId(), EntrySide.CREDIT, amount, to.getBalance()));
        if (fee > 0) {
            Long feeId = accountRepository.findIdByType(AccountType.SYSTEM_FEE);
            entries.add(new LedgerEntry(transaction, feeId, EntrySide.CREDIT, fee, null));
        }
        entryRepository.saveAll(entries);
        return transaction;
    }

    private static String txNo(LocalDateTime now) {
        return Ulid.next(TimeConfig.toOffset(now).toInstant().toEpochMilli());
    }
}
