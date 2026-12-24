package com.hanchi.demo;

import com.hanchi.account.AccountDetailResponse;
import com.hanchi.account.AccountResponse;
import com.hanchi.account.AccountService;
import com.hanchi.account.AccountStatus;
import com.hanchi.auth.TrialTokenIssuer;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.member.Member;
import com.hanchi.member.MemberRole;
import java.util.List;
import org.springframework.stereotype.Service;

/** 누구나 비밀번호 없이 테스트 회원으로 둘러보게 한다. 할 수 있는 일은 SecurityConfig가 토큰의 권한으로 제한한다. */
@Service
class TrialService {

    /** 오늘 보낼 수 있는 돈이 이보다 적은 회원은 건너뛴다. 앞사람이 한도를 다 써도 다음 사람이 송금해 볼 수 있다. */
    static final long MIN_REMAINING_LIMIT = 100_000;

    private final DemoMembers demoMembers;
    private final AccountService accountService;
    private final TrialTokenIssuer tokenIssuer;

    TrialService(DemoMembers demoMembers, AccountService accountService, TrialTokenIssuer tokenIssuer) {
        this.demoMembers = demoMembers;
        this.accountService = accountService;
        this.tokenIssuer = tokenIssuer;
    }

    TrialResponse start(MemberRole role) {
        // 관리자 체험도 테스트 회원의 토큰을 쓴다. 진짜 관리자의 번호와 정보는 토큰에 들어가지 않는다.
        Member member = role == MemberRole.ADMIN ? first() : demoMembers.usable()
                .filter(candidate -> canSend(candidate.getId()))
                .findFirst()
                .orElseGet(this::first);
        return new TrialResponse(tokenIssuer.issue(member.getId(), role == MemberRole.ADMIN),
                tokenIssuer.ttl().toSeconds(), receiverFor(member.getId()));
    }

    private Member first() {
        return demoMembers.usable().findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.TRIAL_NOT_READY));
    }

    private boolean canSend(Long memberId) {
        return activeAccounts(memberId).stream()
                .map(account -> accountService.get(memberId, account.accountNo()))
                .mapToLong(AccountDetailResponse::remainingLimit)
                .anyMatch(remaining -> remaining >= MIN_REMAINING_LIMIT);
    }

    private String receiverFor(Long memberId) {
        return demoMembers.ids().stream()
                .filter(id -> !id.equals(memberId))
                .flatMap(id -> activeAccounts(id).stream())
                .map(AccountResponse::accountNo)
                .findFirst()
                .orElse(null);
    }

    private List<AccountResponse> activeAccounts(Long memberId) {
        return accountService.list(memberId).accounts().stream()
                .filter(account -> account.status() == AccountStatus.ACTIVE)
                .toList();
    }
}
