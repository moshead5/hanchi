package com.hanchi.transfer;

import com.hanchi.account.Account;
import com.hanchi.account.AccountRepository;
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
import com.hanchi.member.MemberService;
import java.time.Clock;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class ChargeService {

    private static final String OPERATION = "POST /api/v1/charges";

    private final AccountRepository accountRepository;
    private final Ledger ledger;
    private final IdempotencyService idempotency;
    private final AccountGate accountGate;
    private final LockRetry lockRetry;
    private final MemberService memberService;
    private final PolicyProperties policy;
    private final Clock clock;

    public ChargeService(AccountRepository accountRepository, Ledger ledger,
            IdempotencyService idempotency, AccountGate accountGate, LockRetry lockRetry, MemberService memberService,
            PolicyProperties policy, Clock clock) {
        this.accountRepository = accountRepository;
        this.ledger = ledger;
        this.idempotency = idempotency;
        this.accountGate = accountGate;
        this.lockRetry = lockRetry;
        this.memberService = memberService;
        this.policy = policy;
        this.clock = clock;
    }

    public IdempotentResult<ChargeResponse> charge(Long memberId, String idempotencyKey, ChargeRequest request) {
        IdempotentRequest idempotent = idempotency.request(memberId, idempotencyKey, OPERATION, request);
        return accountGate.execute(request.accountNo(),
                () -> idempotency.execute(idempotent, ChargeResponse.class, () -> process(idempotent, request)));
    }

    private IdempotentResult<ChargeResponse> process(IdempotentRequest idempotent, ChargeRequest request) {
        if (request.amount() > policy.maxChargeAmount()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST,
                    "한 번에 %,d원까지 충전할 수 있습니다.".formatted(policy.maxChargeAmount()));
        }
        return lockRetry.execute(() -> chargeInTransaction(idempotent, request));
    }

    private IdempotentResult<ChargeResponse> chargeInTransaction(
            IdempotentRequest idempotent, ChargeRequest request) {
        Account account = accountRepository.findOwnedId(request.accountNo(), idempotent.memberId())
                .flatMap(accountRepository::findByIdForUpdate)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
        Optional<IdempotentResult<ChargeResponse>> replay =
                idempotency.findReplay(idempotent, ChargeResponse.class);
        if (replay.isPresent()) {
            return replay.get();
        }

        memberService.requireActive(idempotent.memberId());
        account.requireActive();
        LedgerTransaction transaction = ledger.charge(account, request.amount(), TimeConfig.now(clock));
        ChargeResponse response = ChargeResponse.of(transaction, account.getBalance());
        idempotency.save(idempotent, transaction.getId(), response);
        return IdempotentResult.created(response);
    }
}
