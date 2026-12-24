package com.hanchi.simulation;

import com.hanchi.admin.AuditAction;
import com.hanchi.admin.AuditRecorder;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.simulation.SimulationAccounts.SimulationAccount;
import com.hanchi.simulation.SimulationResponse.Account;
import com.hanchi.simulation.SimulationResponse.Result;
import com.hanchi.simulation.SimulationResponse.Transfer;
import com.hanchi.transfer.TransferRequest;
import com.hanchi.transfer.TransferService;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * 시연용 계좌끼리 송금을 한꺼번에 보내고 돈이 맞는지 확인한다. 송금 API와 같은 서비스를 부르므로 락과 원장을 그대로 거친다.
 * 서버에 부담이 가지 않도록 한 번에 하나만 실행한다.
 */
@Component
class SimulationRunner implements DisposableBean {

    static final int TRANSFERS = 1_000;
    /** DB 연결 10개를 모두 쓰면 그동안 다른 회원의 요청이 기다리므로 2개를 남긴다. */
    static final int CONCURRENCY = 8;

    private static final Logger log = LoggerFactory.getLogger(SimulationRunner.class);

    private final SimulationAccounts simulationAccounts;
    private final TransferService transferService;
    private final AuditRecorder auditRecorder;
    private final LockRetry lockRetry;
    private final Clock clock;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("simulation").factory());
    private volatile Run current;
    private volatile boolean stopping;

    SimulationRunner(SimulationAccounts simulationAccounts, TransferService transferService,
            AuditRecorder auditRecorder, LockRetry lockRetry, Clock clock) {
        this.simulationAccounts = simulationAccounts;
        this.transferService = transferService;
        this.auditRecorder = auditRecorder;
        this.lockRetry = lockRetry;
        this.clock = clock;
    }

    /** 실행을 시작하고 끝나기 전에 돌아온다. */
    synchronized SimulationResponse start(Long adminId) {
        if (current != null && current.status == SimulationStatus.RUNNING) {
            throw new BusinessException(ErrorCode.SIMULATION_RUNNING);
        }
        lockRetry.execute(() -> {
            auditRecorder.record(adminId, AuditAction.TRANSFER_SIMULATION, null, null,
                    "시연용 계좌로 송금 %,d건 동시에 보내기".formatted(TRANSFERS));
            return null;
        });
        Run run = new Run(TimeConfig.toOffset(TimeConfig.now(clock)));
        current = run;
        executor.execute(() -> execute(run));
        return toResponse(run);
    }

    SimulationResponse status() {
        Run run = current;
        return run == null
                ? new SimulationResponse(SimulationStatus.READY, TRANSFERS, CONCURRENCY, 0, 0, null, List.of(),
                        List.of(), null)
                : toResponse(run);
    }

    private void execute(Run run) {
        try {
            List<SimulationAccount> accounts = simulationAccounts.prepare();
            run.before = simulationAccounts.balances(accounts);
            run.accounts = accounts;
            long lastTransactionId = simulationAccounts.lastTransactionId();

            long start = System.nanoTime();
            sendAll(run, accounts);
            long elapsedMs = Duration.ofNanos(System.nanoTime() - start).toMillis();

            run.after = simulationAccounts.balances(accounts);
            run.result = new Result(elapsedMs, simulationAccounts.countTransfers(accounts, lastTransactionId),
                    countWrongAccounts(run));
            run.status = SimulationStatus.COMPLETED;
            log.info("동시 송금 시연을 마쳤습니다. 성공={}, 거절={}, 걸린 시간={}ms, 틀린 계좌={}",
                    run.transfers.size(), run.rejected.get(), elapsedMs, run.result.wrongAccounts());
        } catch (Exception e) {
            log.error("동시 송금 시연이 도중에 멈췄습니다.", e);
            run.status = SimulationStatus.FAILED;
        }
    }

    private void sendAll(Run run, List<SimulationAccount> accounts) throws ExecutionException, InterruptedException {
        try (ExecutorService pool = Executors.newFixedThreadPool(CONCURRENCY)) {
            List<Future<?>> sent = new ArrayList<>();
            for (int i = 0; i < TRANSFERS; i++) {
                sent.add(pool.submit(() -> send(run, accounts)));
            }
            try {
                for (Future<?> future : sent) {
                    future.get();
                }
            } catch (ExecutionException | InterruptedException e) {
                pool.shutdownNow();
                throw e;
            }
        }
    }

    private void send(Run run, List<SimulationAccount> accounts) {
        if (stopping) {
            throw new IllegalStateException("서버를 끄는 중이다");
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int from = random.nextInt(accounts.size());
        int to = (from + random.nextInt(1, accounts.size())) % accounts.size();
        long amount = random.nextInt(1, 11) * 100L;
        try {
            transferService.transfer(accounts.get(from).memberId(), UUID.randomUUID().toString(),
                    new TransferRequest(accounts.get(from).accountNo(), accounts.get(to).accountNo(), amount,
                            "동시 송금 시연"));
            run.transfers.add(new Transfer(from, to, amount));
        } catch (BusinessException e) {
            run.rejected.incrementAndGet();
        }
    }

    /** 성공한 송금을 메모리에서 따로 더하고 뺀 값과 DB의 잔액을 계좌마다 비교한다. */
    private static int countWrongAccounts(Run run) {
        long[] expected = run.before.stream().mapToLong(Long::longValue).toArray();
        for (Transfer transfer : run.sent()) {
            expected[transfer.from()] -= transfer.amount();
            expected[transfer.to()] += transfer.amount();
        }
        return (int) IntStream.range(0, expected.length).filter(i -> expected[i] != run.after.get(i)).count();
    }

    private SimulationResponse toResponse(Run run) {
        SimulationStatus status = run.status;
        List<SimulationAccount> accounts = run.accounts;
        // 끝난 뒤에는 그때 읽은 잔액을 보여준다. 나중에 충전하거나 다시 실행해도 결과가 바뀌지 않는다.
        List<Long> balances = run.after == null ? simulationAccounts.balances(accounts) : run.after;
        List<Transfer> transfers = run.sent();
        return new SimulationResponse(status, TRANSFERS, CONCURRENCY, transfers.size(), run.rejected.get(),
                run.startedAt,
                IntStream.range(0, accounts.size())
                        .mapToObj(i -> new Account(accounts.get(i).accountNo(), run.before.get(i), balances.get(i)))
                        .toList(),
                transfers, status == SimulationStatus.COMPLETED ? run.result : null);
    }

    @Override
    public void destroy() throws InterruptedException {
        stopping = true;
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);
    }

    private static final class Run {

        private final OffsetDateTime startedAt;
        private final List<Transfer> transfers = Collections.synchronizedList(new ArrayList<>());
        private final AtomicInteger rejected = new AtomicInteger();
        private volatile List<Long> before = List.of();
        /** before보다 나중에 쓴다. 계좌가 보이면 시작할 때 잔액도 볼 수 있다. */
        private volatile List<SimulationAccount> accounts = List.of();
        private volatile List<Long> after;
        private volatile Result result;
        /** 마지막에 쓴다. COMPLETED를 본 쪽은 결과도 볼 수 있다. */
        private volatile SimulationStatus status = SimulationStatus.RUNNING;

        private Run(OffsetDateTime startedAt) {
            this.startedAt = startedAt;
        }

        private List<Transfer> sent() {
            synchronized (transfers) {
                return List.copyOf(transfers);
            }
        }
    }
}
