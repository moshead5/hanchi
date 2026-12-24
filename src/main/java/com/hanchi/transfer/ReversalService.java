package com.hanchi.transfer;

import com.hanchi.account.Account;
import com.hanchi.account.AccountRepository;
import com.hanchi.admin.AuditAction;
import com.hanchi.admin.AuditRecorder;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.ledger.Ledger;
import com.hanchi.ledger.LedgerTransaction;
import com.hanchi.ledger.LedgerTransactionRepository;
import com.hanchi.ledger.TransactionType;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * 관리자의 송금 취소. 원래 거래는 그대로 두고 반대 거래를 오늘 날짜로 추가한다. (기획서 E-1)
 * 멱등키를 받지 않는다. 거래당 한 번만 취소되므로 응답을 못 받고 다시 보내도 돈이 두 번 움직이지 않는다.
 */
@Service
public class ReversalService {

    private final AccountRepository accountRepository;
    private final LedgerTransactionRepository transactionRepository;
    private final Ledger ledger;
    private final AuditRecorder auditRecorder;
    private final LockRetry lockRetry;
    private final Clock clock;

    ReversalService(AccountRepository accountRepository, LedgerTransactionRepository transactionRepository,
            Ledger ledger, AuditRecorder auditRecorder, LockRetry lockRetry, Clock clock) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.ledger = ledger;
        this.auditRecorder = auditRecorder;
        this.lockRetry = lockRetry;
        this.clock = clock;
    }

    /** 정지된 계좌와 잠긴 회원의 송금도 취소할 수 있다. 사고가 난 계좌를 먼저 막고 돈을 되돌리는 순서가 자연스럽기 때문이다. */
    public ReverseTransferResponse reverse(Long adminId, String txNo, ReverseTransferRequest request) {
        return lockRetry.execute(() -> {
            LedgerTransaction original = transactionRepository.findByTxNo(txNo)
                    .orElseThrow(() -> new BusinessException(ErrorCode.TRANSACTION_NOT_FOUND));
            if (original.getType() != TransactionType.TRANSFER) {
                throw new BusinessException(ErrorCode.NOT_REVERSIBLE);
            }

            // 송금과 같은 순서로 잠가 데드락을 막는다.
            Long senderId = original.getFromAccountId();
            Long receiverId = original.getToAccountId();
            Account lower = lock(Math.min(senderId, receiverId));
            Account higher = lock(Math.max(senderId, receiverId));
            Account sender = lower.getId().equals(senderId) ? lower : higher;
            Account receiver = sender == lower ? higher : lower;

            // 동시에 들어온 취소는 락에서 기다렸으므로, 락을 얻은 뒤에 확인해야 앞의 취소가 보인다.
            if (transactionRepository.existsByOriginalTxId(original.getId())) {
                throw new BusinessException(ErrorCode.ALREADY_REVERSED);
            }
            if (receiver.getBalance() < original.getAmount()) {
                throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE,
                        "받은 사람의 잔액이 부족해 취소할 수 없습니다.");
            }

            LedgerTransaction reversal = ledger.reverse(original, sender, receiver, TimeConfig.now(clock));
            auditRecorder.record(adminId, AuditAction.TRANSFER_REVERSAL, receiver.getMemberId(), receiver.getId(),
                    original.getId(), request.reason());
            return ReverseTransferResponse.of(reversal, original);
        });
    }

    private Account lock(Long accountId) {
        return accountRepository.findByIdForUpdate(accountId).orElseThrow();
    }
}
