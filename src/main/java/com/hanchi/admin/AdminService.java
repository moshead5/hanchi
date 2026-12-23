package com.hanchi.admin;

import com.hanchi.account.Account;
import com.hanchi.account.AccountRepository;
import com.hanchi.account.AccountStatus;
import com.hanchi.auth.AuthService;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.member.Member;
import com.hanchi.member.MemberRepository;
import com.hanchi.member.MemberRole;
import com.hanchi.member.MemberStatus;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 상태를 바꾸면 같은 트랜잭션에서 감사 로그를 남긴다. 이미 그 상태면 아무것도 바꾸지 않고 로그도 남기지 않는다. */
@Service
public class AdminService {

    private final MemberRepository memberRepository;
    private final MemberQueryRepository memberQueryRepository;
    private final AccountRepository accountRepository;
    private final AuditLogRepository auditLogRepository;
    private final AuthService authService;
    private final LockRetry lockRetry;
    private final Clock clock;

    AdminService(MemberRepository memberRepository, MemberQueryRepository memberQueryRepository,
            AccountRepository accountRepository, AuditLogRepository auditLogRepository, AuthService authService,
            LockRetry lockRetry, Clock clock) {
        this.memberRepository = memberRepository;
        this.memberQueryRepository = memberQueryRepository;
        this.accountRepository = accountRepository;
        this.auditLogRepository = auditLogRepository;
        this.authService = authService;
        this.lockRetry = lockRetry;
        this.clock = clock;
    }

    /** 다음 페이지가 있는지 알기 위해 한 건 더 읽는다. */
    @Transactional(readOnly = true)
    public MemberListResponse listMembers(String keyword, MemberStatus status, Long cursor, int size) {
        Set<MemberStatus> statuses = status == null ? EnumSet.allOf(MemberStatus.class) : EnumSet.of(status);
        List<MemberRow> rows = memberQueryRepository.findPage(
                keyword.strip(), statuses, startOf(cursor), Limit.of(size + 1));

        boolean hasNext = rows.size() > size;
        List<MemberSummaryResponse> members =
                rows.stream().limit(size).map(MemberSummaryResponse::from).toList();
        return new MemberListResponse(members, hasNext ? members.getLast().memberId() : null, hasNext);
    }

    @Transactional(readOnly = true)
    public MemberDetailResponse getMember(Long memberId) {
        return detail(memberRepository.findById(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND)));
    }

    /** 관리자끼리 잠가 아무도 풀 수 없게 되는 일을 막기 위해 관리자는 잠그지 못한다. */
    public MemberDetailResponse changeMemberStatus(Long adminId, Long memberId, ChangeMemberStatusRequest request) {
        return lockRetry.execute(() -> {
            Member member = memberRepository.findByIdForUpdate(memberId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
            if (member.getRole() == MemberRole.ADMIN) {
                throw new BusinessException(ErrorCode.ADMIN_NOT_LOCKABLE);
            }
            if (member.getStatus() == request.status()) {
                return detail(member);
            }
            member.changeStatus(request.status());
            boolean lock = request.status() == MemberStatus.LOCKED;
            audit(adminId, lock ? AuditAction.MEMBER_LOCK : AuditAction.MEMBER_UNLOCK, memberId, null,
                    request.reason());
            MemberDetailResponse response = detail(member);
            if (lock) {
                memberRepository.flush();
                authService.revokeAllTokens(memberId);
            }
            return response;
        });
    }

    /** 송금과 같은 계좌 락을 잡으므로, 동결 응답을 받은 뒤에는 이 계좌의 돈이 움직이지 않는다. */
    public AccountStatusResponse changeAccountStatus(
            Long adminId, String accountNo, ChangeAccountStatusRequest request) {
        return lockRetry.execute(() -> {
            Account account = accountRepository.findUserAccountId(accountNo)
                    .flatMap(accountRepository::findByIdForUpdate)
                    .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
            if (account.getStatus() != request.status()) {
                account.changeStatus(request.status());
                boolean freeze = request.status() == AccountStatus.FROZEN;
                audit(adminId, freeze ? AuditAction.ACCOUNT_FREEZE : AuditAction.ACCOUNT_UNFREEZE,
                        account.getMemberId(), account.getId(), request.reason());
            }
            return new AccountStatusResponse(account.getAccountNo(), account.getStatus());
        });
    }

    @Transactional(readOnly = true)
    public AuditLogListResponse listAuditLogs(Long memberId, Long cursor, int size) {
        List<AuditLogRow> rows = auditLogRepository.findPage(memberId, startOf(cursor), Limit.of(size + 1));

        boolean hasNext = rows.size() > size;
        List<AuditLogResponse> logs = rows.stream().limit(size).map(AuditLogResponse::from).toList();
        return new AuditLogListResponse(logs, hasNext ? logs.getLast().logId() : null, hasNext);
    }

    private void audit(Long adminId, AuditAction action, Long memberId, Long accountId, String reason) {
        auditLogRepository.save(
                new AuditLog(adminId, action, memberId, accountId, reason.strip(), TimeConfig.now(clock)));
    }

    private MemberDetailResponse detail(Member member) {
        return MemberDetailResponse.of(member, accountRepository.findByMemberIdOrderById(member.getId()));
    }

    private static long startOf(Long cursor) {
        return cursor == null ? Long.MAX_VALUE : cursor;
    }
}
