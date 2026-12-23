package com.hanchi.account;

import com.hanchi.common.config.PolicyProperties;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.common.ratelimit.RateLimitProperties;
import com.hanchi.common.ratelimit.RateLimiter;
import com.hanchi.ledger.LedgerTransactionRepository;
import com.hanchi.member.MemberRepository;
import com.hanchi.member.MemberService;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private static final long ACCOUNT_NO_MIN = 100_000_000_000L;
    private static final long ACCOUNT_NO_MAX = 1_000_000_000_000L;

    private final AccountRepository accountRepository;
    private final MemberRepository memberRepository;
    private final MemberService memberService;
    private final LedgerTransactionRepository transactionRepository;
    private final RateLimiter holderLookupLimiter;
    private final RateLimiter passwordCheckLimiter;
    private final LockRetry lockRetry;
    private final PolicyProperties policy;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public AccountService(AccountRepository accountRepository, MemberRepository memberRepository,
            MemberService memberService, LedgerTransactionRepository transactionRepository,
            LockRetry lockRetry, PolicyProperties policy, RateLimitProperties rateLimit, Clock clock) {
        this.accountRepository = accountRepository;
        this.memberRepository = memberRepository;
        this.memberService = memberService;
        this.transactionRepository = transactionRepository;
        // 계좌번호를 차례로 넣어 회원을 찾아내지 못하게 한다.
        this.holderLookupLimiter =
                new RateLimiter(policy.holderLookupsPerMinute(), Duration.ofMinutes(1), clock);
        this.passwordCheckLimiter =
                new RateLimiter(rateLimit.passwordCheck().limit(), rateLimit.passwordCheck().window(), clock);
        this.lockRetry = lockRetry;
        this.policy = policy;
        this.clock = clock;
    }

    /** 동시에 여러 번 요청해도 계좌 수 제한을 넘지 않도록 회원 행을 잠그고 센다. */
    public AccountResponse open(Long memberId) {
        return lockRetry.execute(() -> {
            memberRepository.findByIdForUpdate(memberId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED))
                    .requireActive();
            if (accountRepository.countByMemberId(memberId) >= policy.maxAccountsPerMember()) {
                throw new BusinessException(ErrorCode.ACCOUNT_LIMIT_EXCEEDED);
            }
            return AccountResponse.from(accountRepository.save(Account.open(
                    memberId, newAccountNo(), policy.defaultDailyLimit(), TimeConfig.now(clock))));
        });
    }

    @Transactional(readOnly = true)
    public AccountListResponse list(Long memberId) {
        return new AccountListResponse(accountRepository.findByMemberIdOrderById(memberId).stream()
                .map(AccountResponse::from)
                .toList());
    }

    @Transactional(readOnly = true)
    public AccountDetailResponse get(Long memberId, String accountNo) {
        Account account = accountRepository.findByAccountNoAndMemberId(accountNo, memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
        return detail(account);
    }

    /**
     * 송금과 같은 계좌 락을 잡는다. 진행 중인 송금은 바뀌기 전 한도로, 그다음 송금은 새 한도로 검사된다.
     * 토큰만 훔친 사람이 한도를 올리지 못하도록, 올릴 때는 비밀번호를 다시 확인한다.
     */
    public AccountDetailResponse changeDailyLimit(
            Long memberId, String accountNo, ChangeDailyLimitRequest request) {
        long dailyLimit = request.dailyLimit();
        if (dailyLimit < 1 || dailyLimit > policy.maxDailyLimit()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST,
                    "1일 송금 한도는 1원부터 %,d원까지 설정할 수 있습니다.".formatted(policy.maxDailyLimit()));
        }
        memberService.requireActive(memberId);
        // BCrypt 계산 동안 계좌를 잠그지 않도록 비밀번호는 락을 잡기 전에 확인한다.
        boolean passwordVerified = dailyLimit > get(memberId, accountNo).dailyLimit()
                && verifyPassword(memberId, request.password());
        return lockRetry.execute(() -> {
            Account account = accountRepository.findOwnedId(accountNo, memberId)
                    .flatMap(accountRepository::findByIdForUpdate)
                    .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
            // 확인하는 사이 다른 요청이 한도를 낮췄으면, 이 요청도 한도를 올리는 것이 된다.
            if (dailyLimit > account.getDailyLimit() && !passwordVerified) {
                throw passwordRequired();
            }
            account.changeDailyLimit(dailyLimit);
            return detail(account);
        });
    }

    private boolean verifyPassword(Long memberId, String password) {
        if (password == null || password.isBlank()) {
            throw passwordRequired();
        }
        passwordCheckLimiter.acquire(memberId);
        if (!memberService.matchesPassword(memberId, password)) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH);
        }
        passwordCheckLimiter.reset(memberId);
        return true;
    }

    private static BusinessException passwordRequired() {
        return new BusinessException(ErrorCode.INVALID_REQUEST, "한도를 올리려면 비밀번호를 입력해 주세요.");
    }

    public HolderResponse findHolder(Long memberId, String accountNo) {
        holderLookupLimiter.acquire(memberId);
        String name = accountRepository.findHolderName(accountNo)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
        return new HolderResponse(accountNo, NameMasker.mask(name));
    }

    private AccountDetailResponse detail(Account account) {
        long usedToday = transactionRepository.sumTransferred(
                account.getId(), TimeConfig.now(clock).toLocalDate());
        return AccountDetailResponse.of(account, usedToday);
    }

    /** 다음 번호를 짐작할 수 없도록 순번 대신 무작위 번호를 쓴다. */
    private String newAccountNo() {
        String accountNo;
        do {
            accountNo = String.valueOf(random.nextLong(ACCOUNT_NO_MIN, ACCOUNT_NO_MAX));
        } while (accountRepository.existsByAccountNo(accountNo));
        return accountNo;
    }
}
