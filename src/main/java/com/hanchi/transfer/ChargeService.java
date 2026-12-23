package com.hanchi.transfer;

import com.hanchi.account.Account;
import com.hanchi.account.AccountRepository;
import com.hanchi.common.config.PolicyProperties;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.ledger.Ledger;
import com.hanchi.ledger.LedgerTransaction;
import java.time.Clock;
import org.springframework.stereotype.Service;

@Service
public class ChargeService {

    private final AccountRepository accountRepository;
    private final Ledger ledger;
    private final LockRetry lockRetry;
    private final PolicyProperties policy;
    private final Clock clock;

    public ChargeService(AccountRepository accountRepository, Ledger ledger, LockRetry lockRetry,
            PolicyProperties policy, Clock clock) {
        this.accountRepository = accountRepository;
        this.ledger = ledger;
        this.lockRetry = lockRetry;
        this.policy = policy;
        this.clock = clock;
    }

    public ChargeResponse charge(Long memberId, ChargeRequest request) {
        if (request.amount() > policy.maxChargeAmount()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST,
                    "한 번에 %,d원까지 충전할 수 있습니다.".formatted(policy.maxChargeAmount()));
        }
        return lockRetry.execute(() -> {
            Account account = accountRepository.findOwnedId(request.accountNo(), memberId)
                    .flatMap(accountRepository::findByIdForUpdate)
                    .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
            account.requireActive();
            LedgerTransaction transaction = ledger.charge(account, request.amount(), TimeConfig.now(clock));
            return ChargeResponse.of(transaction, account.getBalance());
        });
    }
}
