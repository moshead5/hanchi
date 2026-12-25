package com.hanchi.ledger;

import com.hanchi.account.Account;
import com.hanchi.account.AccountRepository;
import com.hanchi.account.AccountType;
import com.hanchi.account.NameMasker;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.member.MemberRepository;
import com.hanchi.notification.NotificationType;
import com.hanchi.notification.Notifier;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 잔액 변경과 분개 기록을 항상 함께 한다. 잔액을 바꾸는 코드는 여기에만 둔다.
 * 다른 회원 때문에 잔액이 바뀐 회원에게 알림도 여기서 남긴다. 어떤 기능이 송금하든 알림이 빠지지 않는다.
 * 넘겨받는 계좌는 이미 잠겨 있어야 하고, now는 락을 얻은 뒤의 시각이어야 한다.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class Ledger {

    private final AccountRepository accountRepository;
    private final MemberRepository memberRepository;
    private final LedgerTransactionRepository transactionRepository;
    private final LedgerEntryRepository entryRepository;
    private final Notifier notifier;

    Ledger(AccountRepository accountRepository, MemberRepository memberRepository,
            LedgerTransactionRepository transactionRepository, LedgerEntryRepository entryRepository,
            Notifier notifier) {
        this.accountRepository = accountRepository;
        this.memberRepository = memberRepository;
        this.transactionRepository = transactionRepository;
        this.entryRepository = entryRepository;
        this.notifier = notifier;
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
        // 내 계좌끼리 옮긴 돈은 스스로 한 일이라 알리지 않는다.
        if (!from.getMemberId().equals(to.getMemberId())) {
            notifier.send(to.getMemberId(), NotificationType.TRANSFER_RECEIVED, transaction.getTxNo(), to.getId(),
                    "%s 님이 %,d원을 보냈습니다.".formatted(NameMasker.mask(transaction.getFromName()), amount), now);
        }
        return transaction;
    }

    /** 결제한 회원 차변, 판매 대금 보관 계좌 대변. 보관 계좌는 잔액이 없어 잠그지 않는다. */
    public LedgerTransaction pay(
            Account payer, Long salesAccountId, String merchantName, long amount, LocalDateTime now) {
        LedgerTransaction transaction = transactionRepository.save(new LedgerTransaction(
                txNo(now), TransactionType.PAYMENT, payer.getId(), nameOf(payer), salesAccountId, merchantName,
                amount, null, now));

        payer.withdraw(amount);
        entryRepository.saveAll(List.of(
                new LedgerEntry(transaction, payer.getId(), EntrySide.DEBIT, amount, payer.getBalance()),
                new LedgerEntry(transaction, salesAccountId, EntrySide.CREDIT, amount, null)));
        notifier.send(payer.getMemberId(), NotificationType.PAYMENT_APPROVED, transaction.getTxNo(), payer.getId(),
                "%s에서 %,d원을 결제했습니다.".formatted(merchantName, amount), now);
        return transaction;
    }

    /** 판매 대금 보관 계좌 차변, 결제한 회원 대변 */
    public LedgerTransaction refund(
            Account payer, Long salesAccountId, String merchantName, long amount, LocalDateTime now) {
        LedgerTransaction transaction = transactionRepository.save(new LedgerTransaction(
                txNo(now), TransactionType.REFUND, salesAccountId, merchantName, payer.getId(), nameOf(payer),
                amount, null, now));

        payer.deposit(amount);
        entryRepository.saveAll(List.of(
                new LedgerEntry(transaction, salesAccountId, EntrySide.DEBIT, amount, null),
                new LedgerEntry(transaction, payer.getId(), EntrySide.CREDIT, amount, payer.getBalance())));
        notifier.send(payer.getMemberId(), NotificationType.PAYMENT_REFUNDED, transaction.getTxNo(), payer.getId(),
                "%s에서 결제한 돈 %,d원을 돌려받았습니다.".formatted(merchantName, amount), now);
        return transaction;
    }

    /** 판매 대금 보관 계좌 차변, 가맹점의 회원 계좌 대변 */
    public LedgerTransaction payout(
            Long salesAccountId, String merchantName, Account to, long amount, LocalDateTime now) {
        LedgerTransaction transaction = transactionRepository.save(new LedgerTransaction(
                txNo(now), TransactionType.PAYOUT, salesAccountId, merchantName, to.getId(), nameOf(to),
                amount, null, now));

        to.deposit(amount);
        entryRepository.saveAll(List.of(
                new LedgerEntry(transaction, salesAccountId, EntrySide.DEBIT, amount, null),
                new LedgerEntry(transaction, to.getId(), EntrySide.CREDIT, amount, to.getBalance())));
        notifier.send(to.getMemberId(), NotificationType.PAYOUT_RECEIVED, transaction.getTxNo(), to.getId(),
                "%s의 결제 대금 %,d원이 들어왔습니다.".formatted(merchantName, amount), now);
        return transaction;
    }

    /**
     * 받은 회원 차변, 보낸 회원 대변. 예전 송금이면 수수료 계좌에서도 빼서 보낸 회원에게 함께 돌려준다.
     * 어느 송금을 취소했는지 알아볼 수 있도록 메모를 그대로 옮긴다.
     */
    public LedgerTransaction reverse(
            LedgerTransaction original, Account sender, Account receiver, LocalDateTime now) {
        long amount = original.getAmount();
        long fee = original.getFee();
        LedgerTransaction transaction = transactionRepository.save(new LedgerTransaction(
                txNo(now), TransactionType.REVERSAL, receiver.getId(), nameOf(receiver),
                sender.getId(), nameOf(sender), amount, fee, original.getMemo(), original.getId(), now));

        receiver.withdraw(amount);
        sender.deposit(amount + fee);
        List<LedgerEntry> entries = new ArrayList<>(List.of(
                new LedgerEntry(transaction, receiver.getId(), EntrySide.DEBIT, amount, receiver.getBalance()),
                new LedgerEntry(transaction, sender.getId(), EntrySide.CREDIT, amount + fee, sender.getBalance())));
        if (fee > 0) {
            Long feeAccountId = accountRepository.findIdByType(AccountType.SYSTEM_FEE);
            entries.add(new LedgerEntry(transaction, feeAccountId, EntrySide.DEBIT, fee, null));
        }
        entryRepository.saveAll(entries);
        notifyReversal(transaction, original, sender, receiver, now);
        return transaction;
    }

    /** 관리자가 한 일이라 두 회원 모두 모른다. 보낸 회원에게는 돌아온 돈을, 받은 회원에게는 나간 돈을 알린다. */
    private void notifyReversal(LedgerTransaction transaction, LedgerTransaction original, Account sender,
            Account receiver, LocalDateTime now) {
        notifier.send(sender.getMemberId(), NotificationType.TRANSFER_REFUNDED, transaction.getTxNo(),
                sender.getId(), "%s 님에게 보낸 송금이 취소되어 %,d원을 돌려받았습니다.".formatted(
                        NameMasker.mask(original.getToName()), transaction.getAmount() + transaction.getFee()), now);
        if (!sender.getMemberId().equals(receiver.getMemberId())) {
            notifier.send(receiver.getMemberId(), NotificationType.TRANSFER_TAKEN_BACK, transaction.getTxNo(),
                    receiver.getId(), "%s 님이 보낸 송금이 취소되어 %,d원이 빠져나갔습니다.".formatted(
                            NameMasker.mask(original.getFromName()), transaction.getAmount()), now);
        }
    }

    private String nameOf(Account account) {
        return memberRepository.findName(account.getMemberId()).orElseThrow();
    }

    private static String txNo(LocalDateTime now) {
        return Ulid.next(TimeConfig.toOffset(now).toInstant().toEpochMilli());
    }
}
