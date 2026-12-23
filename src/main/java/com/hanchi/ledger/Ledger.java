package com.hanchi.ledger;

import com.hanchi.account.Account;
import com.hanchi.account.AccountRepository;
import com.hanchi.account.AccountType;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.member.MemberRepository;
import java.time.LocalDateTime;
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
    private final MemberRepository memberRepository;
    private final LedgerTransactionRepository transactionRepository;
    private final LedgerEntryRepository entryRepository;

    Ledger(AccountRepository accountRepository, MemberRepository memberRepository,
            LedgerTransactionRepository transactionRepository, LedgerEntryRepository entryRepository) {
        this.accountRepository = accountRepository;
        this.memberRepository = memberRepository;
        this.transactionRepository = transactionRepository;
        this.entryRepository = entryRepository;
    }

    /** SYSTEM_CASH 차변, 회원 계좌 대변 */
    public LedgerTransaction charge(Account account, long amount, LocalDateTime now) {
        Long cashId = accountRepository.findIdByType(AccountType.SYSTEM_CASH);
        LedgerTransaction transaction = transactionRepository.save(new LedgerTransaction(
                txNo(now), TransactionType.CHARGE, cashId, null, account.getId(), nameOf(account),
                amount, null, now));

        account.deposit(amount);
        entryRepository.saveAll(List.of(
                new LedgerEntry(transaction, cashId, EntrySide.DEBIT, amount, null),
                new LedgerEntry(transaction, account.getId(), EntrySide.CREDIT, amount, account.getBalance())));
        return transaction;
    }

    /** 보내는 회원 차변, 받는 회원 대변 */
    public LedgerTransaction transfer(Account from, Account to, long amount, String memo, LocalDateTime now) {
        LedgerTransaction transaction = transactionRepository.save(new LedgerTransaction(
                txNo(now), TransactionType.TRANSFER, from.getId(), nameOf(from), to.getId(), nameOf(to),
                amount, memo, now));

        from.withdraw(amount);
        to.deposit(amount);
        entryRepository.saveAll(List.of(
                new LedgerEntry(transaction, from.getId(), EntrySide.DEBIT, amount, from.getBalance()),
                new LedgerEntry(transaction, to.getId(), EntrySide.CREDIT, amount, to.getBalance())));
        return transaction;
    }

    private String nameOf(Account account) {
        return memberRepository.findName(account.getMemberId()).orElseThrow();
    }

    private static String txNo(LocalDateTime now) {
        return Ulid.next(TimeConfig.toOffset(now).toInstant().toEpochMilli());
    }
}
