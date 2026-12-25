package com.hanchi.transfer;

import com.hanchi.account.Account;
import com.hanchi.account.AccountRepository;
import com.hanchi.account.NameMasker;
import com.hanchi.common.config.PolicyProperties;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.AccountGate;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.common.idempotency.IdempotencyService;
import com.hanchi.common.idempotency.IdempotentRequest;
import com.hanchi.common.idempotency.IdempotentResult;
import com.hanchi.ledger.Ledger;
import com.hanchi.ledger.LedgerTransaction;
import com.hanchi.ledger.LedgerTransactionRepository;
import com.hanchi.ledger.TransactionType;
import com.hanchi.member.MemberService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferService {

    private static final String OPERATION = "POST /api/v1/transfers";

    private record LockedAccounts(Account from, Account to) {
    }

    private final AccountRepository accountRepository;
    private final LedgerTransactionRepository transactionRepository;
    private final Ledger ledger;
    private final IdempotencyService idempotency;
    private final AccountGate accountGate;
    private final LockRetry lockRetry;
    private final MemberService memberService;
    private final PolicyProperties policy;
    private final Clock clock;

    public TransferService(AccountRepository accountRepository,
            LedgerTransactionRepository transactionRepository, Ledger ledger,
            IdempotencyService idempotency, AccountGate accountGate, LockRetry lockRetry, MemberService memberService,
            PolicyProperties policy, Clock clock) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.ledger = ledger;
        this.idempotency = idempotency;
        this.accountGate = accountGate;
        this.lockRetry = lockRetry;
        this.memberService = memberService;
        this.policy = policy;
        this.clock = clock;
    }

    public IdempotentResult<TransferResponse> transfer(
            Long memberId, String idempotencyKey, TransferRequest request) {
        IdempotentRequest idempotent = idempotency.request(memberId, idempotencyKey, OPERATION, request);
        return accountGate.execute(request.fromAccountNo(), request.toAccountNo(),
                () -> idempotency.execute(idempotent, TransferResponse.class, () -> process(idempotent, request)));
    }

    private IdempotentResult<TransferResponse> process(IdempotentRequest idempotent, TransferRequest request) {
        validate(request);
        return lockRetry.execute(() -> transferInTransaction(idempotent, request));
    }

    /**
     * 부른 쪽의 트랜잭션에서 송금한다. 예약 송금이 송금과 예약의 상태를 함께 저장하는 데 쓴다.
     * 중복은 막지 않으므로 부르는 쪽이 자기 상태를 잠그고 막아야 한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public LedgerTransaction transferInCurrentTransaction(Long memberId, TransferRequest request) {
        validate(request);
        return move(memberId, lockAccounts(memberId, request), request);
    }

    private void validate(TransferRequest request) {
        if (request.fromAccountNo().equals(request.toAccountNo())) {
            throw new BusinessException(ErrorCode.SAME_ACCOUNT);
        }
        if (request.amount() > policy.maxTransferAmount()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST,
                    "한 번에 %,d원까지 보낼 수 있습니다.".formatted(policy.maxTransferAmount()));
        }
    }

    private IdempotentResult<TransferResponse> transferInTransaction(
            IdempotentRequest idempotent, TransferRequest request) {
        LockedAccounts accounts = lockAccounts(idempotent.memberId(), request);
        Optional<IdempotentResult<TransferResponse>> replay =
                idempotency.findReplay(idempotent, TransferResponse.class);
        if (replay.isPresent()) {
            return replay.get();
        }

        LedgerTransaction transaction = move(idempotent.memberId(), accounts, request);
        TransferResponse response = TransferResponse.of(transaction, accounts.from().getBalance());
        idempotency.save(idempotent, transaction.getId(), response);
        return IdempotentResult.created(response);
    }

    private LockedAccounts lockAccounts(Long memberId, TransferRequest request) {
        Long fromId = accountRepository.findOwnedId(request.fromAccountNo(), memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
        Long toId = accountRepository.findUserAccountId(request.toAccountNo())
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));

        // 서로 반대 방향으로 동시에 송금해도 데드락이 나지 않도록 항상 작은 ID부터 한 행씩 잠근다.
        Account lower = lock(Math.min(fromId, toId));
        Account higher = lock(Math.max(fromId, toId));
        return lower.getId().equals(fromId) ? new LockedAccounts(lower, higher) : new LockedAccounts(higher, lower);
    }

    private LedgerTransaction move(Long memberId, LockedAccounts accounts, TransferRequest request) {
        Account from = accounts.from();
        Account to = accounts.to();
        // 자정 전후로 락을 기다린 거래의 원장 순서와 기준일이 뒤바뀌지 않도록 락을 얻은 뒤 시각을 정한다.
        LocalDateTime now = TimeConfig.now(clock);
        memberService.requireActive(memberId);
        from.requireActive();
        to.requireActive();
        if (from.getBalance() < request.amount()) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
        }
        long usedToday = transactionRepository.sumSpent(from.getId(), now.toLocalDate());
        if (usedToday + request.amount() > from.getDailyLimit()) {
            throw new BusinessException(ErrorCode.DAILY_LIMIT_EXCEEDED);
        }

        return ledger.transfer(from, to, request.amount(), request.memo(), now);
    }

    private Account lock(Long accountId) {
        return accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
    }

    /** 당사자가 아니면 거래가 없을 때와 같은 응답을 준다. */
    @Transactional(readOnly = true)
    public TransactionResponse get(Long memberId, String txNo) {
        LedgerTransaction transaction = transactionRepository.findByTxNo(txNo)
                .orElseThrow(() -> new BusinessException(ErrorCode.TRANSACTION_NOT_FOUND));
        Long fromMemberId = memberIdOf(transaction.getFromAccountId());
        Long toMemberId = memberIdOf(transaction.getToAccountId());
        boolean sent = memberId.equals(fromMemberId);
        if (!sent && !memberId.equals(toMemberId)) {
            throw new BusinessException(ErrorCode.TRANSACTION_NOT_FOUND);
        }

        // 수수료는 보낸 사람만 냈다. 취소 거래에서는 돌려받는 쪽이 그 사람이다.
        boolean reversal = transaction.getType() == TransactionType.REVERSAL;
        boolean paidFee = memberId.equals(reversal ? toMemberId : fromMemberId);
        String name = sent ? transaction.getToName() : transaction.getFromName();
        String counterpartyName = transaction.getType().withMerchant() ? name : NameMasker.mask(name);
        return new TransactionResponse(transaction.getTxNo(), transaction.getType(), transaction.getAmount(),
                paidFee ? transaction.getFee() : 0, sent ? TransferDirection.OUT : TransferDirection.IN,
                counterpartyName, transactionRepository.existsByOriginalTxId(transaction.getId()),
                TimeConfig.toOffset(transaction.getCreatedAt()));
    }

    /** 시스템 계좌는 null */
    private Long memberIdOf(Long accountId) {
        return accountRepository.findById(accountId).orElseThrow().getMemberId();
    }
}
