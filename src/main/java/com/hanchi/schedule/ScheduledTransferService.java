package com.hanchi.schedule;

import com.hanchi.account.Account;
import com.hanchi.account.AccountRepository;
import com.hanchi.common.config.PolicyProperties;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.common.idempotency.IdempotencyService;
import com.hanchi.common.idempotency.IdempotentRequest;
import com.hanchi.common.idempotency.IdempotentResult;
import com.hanchi.member.MemberService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 예약 송금과 자동이체의 등록, 조회, 취소. 실제로 보내는 일은 {@link ScheduledTransferRunner}가 한다. */
@Service
public class ScheduledTransferService {

    private static final String OPERATION = "POST /api/v1/scheduled-transfers";
    private static final int RECENT_RUNS = 20;

    private final ScheduledTransferRepository repository;
    private final ScheduledTransferRunRepository runRepository;
    private final AccountRepository accountRepository;
    private final MemberService memberService;
    private final IdempotencyService idempotency;
    private final LockRetry lockRetry;
    private final PolicyProperties policy;
    private final Clock clock;

    ScheduledTransferService(ScheduledTransferRepository repository, ScheduledTransferRunRepository runRepository,
            AccountRepository accountRepository, MemberService memberService, IdempotencyService idempotency,
            LockRetry lockRetry, PolicyProperties policy, Clock clock) {
        this.repository = repository;
        this.runRepository = runRepository;
        this.accountRepository = accountRepository;
        this.memberService = memberService;
        this.idempotency = idempotency;
        this.lockRetry = lockRetry;
        this.policy = policy;
        this.clock = clock;
    }

    /** 두 번 등록되면 돈도 두 번 나가므로 송금처럼 멱등키를 받는다. 잔액과 한도는 보내는 날에 확인한다. */
    public IdempotentResult<ScheduleTransferResponse> schedule(
            Long memberId, String idempotencyKey, ScheduleTransferRequest request) {
        IdempotentRequest idempotent = idempotency.request(memberId, idempotencyKey, OPERATION, request);
        return idempotency.execute(idempotent, ScheduleTransferResponse.class, () -> {
            if (request.fromAccountNo().equals(request.toAccountNo())) {
                throw new BusinessException(ErrorCode.SAME_ACCOUNT);
            }
            if (request.amount() > policy.maxTransferAmount()) {
                throw new BusinessException(ErrorCode.INVALID_REQUEST,
                        "한 번에 %,d원까지 보낼 수 있습니다.".formatted(policy.maxTransferAmount()));
            }
            return lockRetry.execute(() -> scheduleInTransaction(idempotent, request));
        });
    }

    private IdempotentResult<ScheduleTransferResponse> scheduleInTransaction(
            IdempotentRequest idempotent, ScheduleTransferRequest request) {
        Long fromId = accountRepository.findOwnedId(request.fromAccountNo(), idempotent.memberId())
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
        Long toId = accountRepository.findUserAccountId(request.toAccountNo())
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));

        // 같은 키로 동시에 온 요청을 한 줄로 세우고 예약 수도 정확히 센다. 저장할 때 외래 키가 받는 계좌도 잠그므로,
        // 송금과 데드락이 나지 않게 처음부터 두 계좌를 작은 ID부터 잠근다.
        Account lower = lock(Math.min(fromId, toId));
        Account higher = lock(Math.max(fromId, toId));
        Optional<IdempotentResult<ScheduleTransferResponse>> replay =
                idempotency.findReplay(idempotent, ScheduleTransferResponse.class);
        if (replay.isPresent()) {
            return replay.get();
        }

        LocalDateTime now = TimeConfig.now(clock);
        LocalDateTime firstRunAt = request.date().atTime(request.hour(), 0);
        if (!firstRunAt.isAfter(now) || request.date().isAfter(now.toLocalDate().plusYears(1))) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "지금부터 1년 안의 시각을 골라 주세요.");
        }
        memberService.requireActive(idempotent.memberId());
        lower.requireActive();
        higher.requireActive();
        if (repository.countByFromAccountIdAndStatus(fromId, ScheduleStatus.ACTIVE)
                >= policy.maxSchedulesPerAccount()) {
            throw new BusinessException(ErrorCode.SCHEDULE_LIMIT_EXCEEDED);
        }

        ScheduleTransferResponse response = ScheduleTransferResponse.of(repository.save(new ScheduledTransfer(
                idempotent.memberId(), fromId, toId, request.amount(), request.memo(),
                request.repeat(), firstRunAt, now)));
        idempotency.save(idempotent, null, response);
        return IdempotentResult.created(response);
    }

    private Account lock(Long accountId) {
        return accountRepository.findByIdForUpdate(accountId).orElseThrow();
    }

    @Transactional(readOnly = true)
    public ScheduleListResponse list(Long memberId) {
        return new ScheduleListResponse(
                repository.findActive(memberId).stream().map(ScheduleResponse::from).toList(),
                runRepository.findRecent(memberId, Limit.of(RECENT_RUNS)).stream()
                        .map(ScheduleRunResponse::from).toList());
    }

    /**
     * 보내는 중이면 끝날 때까지 락에서 기다린다. 먼저 취소하면 돈이 나가지 않고, 먼저 보냈으면 취소를 거절한다.
     * 이미 취소한 것을 다시 취소하면 성공으로 본다. 응답을 못 받고 다시 누를 수 있기 때문이다.
     */
    public void cancel(Long memberId, Long scheduleId) {
        lockRetry.execute(() -> {
            ScheduledTransfer schedule = repository.findOwnedForUpdate(scheduleId, memberId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.SCHEDULE_NOT_FOUND));
            if (schedule.getStatus() == ScheduleStatus.ENDED) {
                throw new BusinessException(ErrorCode.SCHEDULE_ENDED);
            }
            schedule.cancel();
            return null;
        });
    }
}
