package com.hanchi.schedule;

import com.hanchi.account.AccountRepository;
import com.hanchi.account.NameMasker;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.AccountGate;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.ledger.LedgerTransaction;
import com.hanchi.notification.NotificationType;
import com.hanchi.notification.Notifier;
import com.hanchi.transfer.TransferService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

/**
 * 보낼 때가 된 예약을 차례로 보낸다. 송금, 회차의 결과, 다음 회차로 넘기는 일을 한 트랜잭션으로 저장한다.
 * 도중에 서버가 죽으면 셋 다 남거나 셋 다 남지 않으므로, 다시 켰을 때 남은 회차만 보내면 빠지거나 두 번 나가지 않는다.
 * 서버가 꺼져 시각을 놓친 회차도 켜지는 대로 보낸다.
 */
@Component
public class ScheduledTransferRunner {

    private static final Logger log = LoggerFactory.getLogger(ScheduledTransferRunner.class);

    private static final DateTimeFormatter OCCURRENCE = DateTimeFormatter.ofPattern("yyyyMMddHH");

    private final ScheduledTransferRepository repository;
    private final ScheduledTransferRunRepository runRepository;
    private final TransferService transferService;
    private final AccountGate accountGate;
    private final LockRetry lockRetry;
    private final AccountRepository accountRepository;
    private final Notifier notifier;
    private final Clock clock;
    private final boolean auto;

    ScheduledTransferRunner(ScheduledTransferRepository repository, ScheduledTransferRunRepository runRepository,
            TransferService transferService, AccountGate accountGate, LockRetry lockRetry,
            AccountRepository accountRepository, Notifier notifier, Clock clock,
            @Value("${hanchi.scheduled-transfer.auto}") boolean auto) {
        this.repository = repository;
        this.runRepository = runRepository;
        this.transferService = transferService;
        this.accountGate = accountGate;
        this.lockRetry = lockRetry;
        this.accountRepository = accountRepository;
        this.notifier = notifier;
        this.clock = clock;
        this.auto = auto;
    }

    /** 앞의 실행이 끝난 뒤부터 간격을 재므로 겹쳐 실행되지 않는다. */
    @Scheduled(fixedDelayString = "${hanchi.scheduled-transfer.check-interval}")
    void start() {
        if (auto) {
            runDue();
        }
    }

    /** 한 건이 실패해도 나머지는 계속 보낸다. DB에 연결할 수 없으면 멈추고 다음 주기에 이어서 한다. */
    void runDue() {
        try {
            for (DueTransfer due : repository.findDue(TimeConfig.now(clock))) {
                try {
                    run(due);
                } catch (TransactionException | DataAccessResourceFailureException e) {
                    throw e;
                } catch (RuntimeException e) {
                    log.error("예약 송금을 처리하지 못했습니다. 다음 주기에 다시 시도합니다. 예약={}", due.scheduleId(), e);
                }
            }
        } catch (RuntimeException e) {
            log.error("예약 송금을 멈췄습니다. 다음 주기에 이어서 보냅니다.", e);
        }
    }

    void run(DueTransfer due) {
        try {
            accountGate.execute(due.fromAccountNo(), due.toAccountNo(), () -> lockRetry.execute(() -> {
                send(due);
                return null;
            }));
        } catch (BusinessException e) {
            // 요청이 몰려 시작하지 못한 것은 회원의 실패가 아니므로 기록하지 않고 다음 주기에 다시 보낸다.
            if (e.errorCode() == ErrorCode.TEMPORARILY_BUSY) {
                log.warn("요청이 몰려 예약 송금을 다음 주기로 미룹니다. 예약={}", due.scheduleId());
                return;
            }
            // 거절된 송금의 트랜잭션은 되돌려졌으므로 결과는 새 트랜잭션에 남긴다.
            lockRetry.execute(() -> {
                recordFailure(due, e.errorCode());
                return null;
            });
        }
    }

    /** 예약을 먼저 잠그고 계좌를 잠근다. 계좌를 잠근 채로 이미 있는 예약을 잠그는 코드는 없어야 한다. */
    private void send(DueTransfer due) {
        ScheduledTransfer schedule = repository.findByIdForUpdate(due.scheduleId()).orElseThrow();
        if (!schedule.isWaitingFor(due)) {
            return;
        }
        LedgerTransaction transaction = transferService.transferInCurrentTransaction(due.memberId(), due.toRequest());
        runRepository.save(ScheduledTransferRun.sent(schedule, transaction.getId(), transaction.getCreatedAt()));
        schedule.finishOccurrence();
    }

    private void recordFailure(DueTransfer due, ErrorCode reason) {
        ScheduledTransfer schedule = repository.findByIdForUpdate(due.scheduleId()).orElseThrow();
        if (!schedule.isWaitingFor(due)) {
            return;
        }
        LocalDateTime now = TimeConfig.now(clock);
        boolean firstFailure = !schedule.isPostponed();
        if (schedule.postpone(reason, now)) {
            // 매시 정각에 다시 실패할 때마다 알리지는 않는다.
            if (firstFailure) {
                notifySender(schedule, due, NotificationType.SCHEDULE_DELAYED, reason,
                        "오늘 자정 전까지 매시 정각에 다시 시도합니다.", now);
            }
            log.info("예약 송금을 미룹니다. 예약={}, 이유={}, 다음 시도={}",
                    due.scheduleId(), reason, schedule.getNextAttemptAt());
            return;
        }
        log.info("예약 송금이 실패로 끝났습니다. 예약={}, 이유={}", due.scheduleId(), reason);
        runRepository.save(ScheduledTransferRun.failed(schedule, reason, now));
        notifySender(schedule, due, NotificationType.SCHEDULE_FAILED, reason,
                schedule.getRepeatType() == RepeatType.MONTHLY ? "다음 달에는 예정대로 보냅니다." : "다시 보내지 않습니다.", now);
        schedule.finishOccurrence();
    }

    private void notifySender(ScheduledTransfer schedule, DueTransfer due, NotificationType type, ErrorCode reason,
            String next, LocalDateTime now) {
        String kind = schedule.getRepeatType() == RepeatType.MONTHLY ? "자동이체" : "예약 송금";
        String receiver = NameMasker.mask(accountRepository.findHolderName(due.toAccountNo()).orElseThrow());
        // 예약과 회차가 같으면 같은 값이 되어, 지연과 실패를 회차마다 한 번씩만 알린다.
        String eventId = "S%d-%s-%s".formatted(schedule.getId(), due.scheduledAt().format(OCCURRENCE),
                type == NotificationType.SCHEDULE_DELAYED ? "D" : "F");
        notifier.send(schedule.getMemberId(), type, eventId, schedule.getFromAccountId(),
                "%s 님에게 %,d원을 보내지 못했습니다(%s). %s %s".formatted(
                        receiver, due.amount(), kind, reason.message(), next), now);
    }
}
