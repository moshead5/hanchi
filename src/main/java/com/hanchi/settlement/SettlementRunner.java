package com.hanchi.settlement;

import com.hanchi.admin.AuditAction;
import com.hanchi.admin.AuditRecorder;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.payment.PayoutService;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 밀린 날짜를 오래된 날부터 하루씩 정산한다. 정산은 스레드 하나로만 실행한다.
 * 서버가 한 대라는 전제이므로, 실행 중인 것이 없는데 RUNNING이면 도중에 죽은 정산으로 보고 이어서 실행한다.
 */
@Component
public class SettlementRunner implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(SettlementRunner.class);
    /** 자정 직전에 시작한 거래가 커밋될 시간을 두고 전날을 마감한다. */
    private static final Duration CLOSING_DELAY = Duration.ofMinutes(30);

    private final SettlementRepository repository;
    private final AuditRecorder auditRecorder;
    private final PayoutService payoutService;
    private final LockRetry lockRetry;
    private final JobOperator jobOperator;
    private final JobRepository jobRepository;
    private final Job job;
    private final Clock clock;
    private final boolean auto;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("settlement").factory());
    /** 관리자가 요청해 RUNNING으로 바꿨지만 아직 끝나지 않은 정산 수 */
    private int requested;

    SettlementRunner(SettlementRepository repository, AuditRecorder auditRecorder, PayoutService payoutService,
            LockRetry lockRetry, JobOperator jobOperator, JobRepository jobRepository, Job settlementJob, Clock clock,
            @Value("${hanchi.settlement.auto}") boolean auto) {
        this.repository = repository;
        this.auditRecorder = auditRecorder;
        this.payoutService = payoutService;
        this.lockRetry = lockRetry;
        this.jobOperator = jobOperator;
        this.jobRepository = jobRepository;
        this.job = settlementJob;
        this.clock = clock;
        this.auto = auto;
    }

    /** 전날 정산은 00:30에 시작된다. 그 뒤로도 계속 확인해, 실패한 정산은 10분 안에 이어서 실행한다. */
    @Scheduled(cron = "${hanchi.settlement.check-cron}", zone = "Asia/Seoul")
    @EventListener(ApplicationReadyEvent.class)
    void start() {
        if (auto) {
            executor.execute(this::settlePending);
        }
    }

    /** 관리자가 요청한 날짜를 백그라운드에서 정산하고, 끝나면 밀린 다음 날짜도 이어서 정산한다. */
    void request(Long adminId, LocalDate date) {
        Settlement claimed;
        synchronized (this) {
            claimed = claim(date, adminId);
            requested++;
        }
        executor.execute(() -> {
            try {
                run(claimed);
            } finally {
                synchronized (this) {
                    requested--;
                }
            }
            settlePending();
        });
    }

    /** 맞지 않는 날(MISMATCH)이 나오면 멈춘다. 사람이 원인을 확인하기 전에 다음 날로 넘어가지 않는다. */
    void settlePending() {
        try {
            recover();
            for (Optional<LocalDate> date = nextDate(); date.isPresent(); date = nextDate()) {
                if (run(claim(date.get(), null)) != SettlementStatus.COMPLETED) {
                    return;
                }
            }
            // 안 맞는 날이 있으면 그 원인을 확인할 때까지 대금도 지급하지 않는다.
            repository.findLatest().filter(latest -> latest.status() == SettlementStatus.COMPLETED)
                    .ifPresent(latest -> payoutService.payAll(latest.businessDate()));
        } catch (BusinessException e) {
            log.info("정산을 미룹니다. 이유={}", e.errorCode());
        } catch (RuntimeException e) {
            log.error("정산을 시작하지 못했습니다. 다음 주기에 다시 시도합니다.", e);
        }
    }

    /** 프로세스가 죽으면 정산도 Spring Batch의 기록도 실행 중으로 남아 다시 시작할 수 없으므로 먼저 실패로 바꾼다. */
    private synchronized void recover() {
        if (requested > 0) {
            return;
        }
        for (JobExecution execution : jobRepository.findRunningJobExecutions(job.getName())) {
            jobOperator.recover(execution);
        }
        int failed = repository.failRunning(TimeConfig.now(clock));
        if (failed > 0) {
            log.warn("도중에 멈춘 정산을 이어서 실행합니다.");
        }
    }

    private Optional<LocalDate> nextDate() {
        return repository.findLatest()
                .map(latest -> switch (latest.status()) {
                    case COMPLETED -> Optional.of(latest.businessDate().plusDays(1));
                    case FAILED -> Optional.of(latest.businessDate());
                    case RUNNING, MISMATCH -> Optional.<LocalDate>empty();
                })
                .orElseGet(repository::findFirstLedgerDate)
                .filter(date -> !date.isAfter(lastDate()));
    }

    private LocalDate lastDate() {
        return TimeConfig.now(clock).minus(CLOSING_DELAY).toLocalDate().minusDays(1);
    }

    /** 같은 날짜를 동시에 두 번 시작하지 못하도록 RUNNING으로 먼저 바꾼다. */
    private Settlement claim(LocalDate date, Long adminId) {
        LocalDate first = repository.findFirstLedgerDate().orElse(null);
        if (first == null || date.isBefore(first) || date.isAfter(lastDate())) {
            throw new BusinessException(ErrorCode.INVALID_SETTLEMENT_DATE,
                    "첫 거래가 있는 날부터 어제까지 정산할 수 있습니다. 어제는 00:30부터 됩니다.");
        }
        try {
            return lockRetry.execute(() -> {
                if (date.isAfter(first) && repository.findStatus(date.minusDays(1))
                        .filter(status -> status == SettlementStatus.COMPLETED).isEmpty()) {
                    throw new BusinessException(ErrorCode.PREVIOUS_DAY_NOT_SETTLED);
                }
                int attempt = markRunning(date);
                if (adminId != null) {
                    auditRecorder.record(adminId, AuditAction.SETTLEMENT_RUN, null, null, "정산 날짜 " + date);
                }
                return new Settlement(date, SettlementStatus.RUNNING, attempt);
            });
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.SETTLEMENT_RUNNING);
        }
    }

    private int markRunning(LocalDate date) {
        Settlement current = repository.findForUpdate(date).orElse(null);
        if (current == null) {
            repository.insertRunning(date, TimeConfig.now(clock));
            return 1;
        }
        int attempt = switch (current.status()) {
            case RUNNING -> throw new BusinessException(ErrorCode.SETTLEMENT_RUNNING);
            case COMPLETED -> throw new BusinessException(ErrorCode.SETTLEMENT_COMPLETED);
            case MISMATCH -> current.attempt() + 1;
            case FAILED -> canResume(current) ? current.attempt() : current.attempt() + 1;
        };
        repository.restart(date, attempt, TimeConfig.now(clock));
        return attempt;
    }

    /** 커밋 중에 DB 연결이 끊기면 결과를 알 수 없어(UNKNOWN) 이어서 실행할 수 없다. 이때는 처음부터 다시 한다. */
    private boolean canResume(Settlement settlement) {
        JobExecution last = jobRepository.getLastJobExecution(job.getName(), parameters(settlement));
        return last == null || last.getStatus() == BatchStatus.FAILED || last.getStatus() == BatchStatus.STOPPED;
    }

    private SettlementStatus run(Settlement settlement) {
        LocalDate date = settlement.businessDate();
        try {
            jobOperator.start(job, parameters(settlement));
        } catch (Exception e) {
            log.error("정산 작업을 실행하지 못했습니다. 기준일={}", date, e);
        }
        SettlementStatus status = repository.findStatus(date).orElseThrow();
        if (status == SettlementStatus.RUNNING) {
            // 끝까지 갔으면 마지막 단계가 상태를 바꿨을 것이다.
            repository.failRunning(TimeConfig.now(clock));
            status = SettlementStatus.FAILED;
        }
        if (status == SettlementStatus.COMPLETED) {
            log.info("정산을 마쳤습니다. 기준일={}", date);
        } else {
            log.error("정산을 확인해야 합니다. 기준일={}, 상태={}", date, status);
        }
        return status;
    }

    private static JobParameters parameters(Settlement settlement) {
        return new JobParametersBuilder()
                .addLocalDate(SettlementJobConfig.DATE, settlement.businessDate())
                .addLong(SettlementJobConfig.ATTEMPT, (long) settlement.attempt())
                .toJobParameters();
    }

    /** 끝나지 못한 정산은 다음에 켤 때 이어서 실행한다. */
    @Override
    public void destroy() throws InterruptedException {
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);
    }
}
