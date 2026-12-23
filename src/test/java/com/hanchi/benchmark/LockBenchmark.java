package com.hanchi.benchmark;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import org.flywaydb.core.Flyway;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 락 전략 3가지를 같은 부하로 비교한다. 실행: gradlew lockBenchmark
 * 콘솔은 Windows에서 글자가 깨지지 않게 영어로만 출력하고, 한국어 결과표는 파일로 남긴다.
 */
public final class LockBenchmark {

    private static final int CONCURRENCY = Integer.getInteger("bench.concurrency", 32);
    private static final int ACCOUNTS = Integer.getInteger("bench.accounts", 1_000);
    private static final int WARMUP_SECONDS = Integer.getInteger("bench.warmup", 5);
    private static final int MEASURE_SECONDS = Integer.getInteger("bench.seconds", 15);
    private static final int ROUNDS = Integer.getInteger("bench.rounds", 3);
    private static final int MAX_RETRIES = Integer.getInteger("bench.retries", 3);
    private static final int MAX_BACKOFF_MILLIS = 50;
    private static final long INITIAL_BALANCE = 1_000_000_000_000L;
    private static final long AMOUNT = 1_000;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private long firstAccountId;

    private LockBenchmark(HikariDataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }

    public static void main(String[] args) throws Exception {
        // 컨테이너와 커넥션 풀의 시작 로그를 숨겨 측정 결과만 보이게 한다.
        ((Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME)).setLevel(Level.WARN);
        try (MySQLContainer mysql = new MySQLContainer("mysql:8.4").withUsername("root")) {
            mysql.start();
            Flyway.configure().dataSource(mysql.getJdbcUrl(), "root", mysql.getPassword()).load().migrate();
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(mysql.getJdbcUrl());
            config.setUsername("root");
            config.setPassword(mysql.getPassword());
            config.setMaximumPoolSize(CONCURRENCY);
            config.setTransactionIsolation("TRANSACTION_READ_COMMITTED");
            config.setConnectionInitSql("SET SESSION innodb_lock_wait_timeout = 3");
            try (HikariDataSource dataSource = new HikariDataSource(config)) {
                new LockBenchmark(dataSource).run();
            }
        }
    }

    private void run() throws Exception {
        jdbc.execute("alter table account add column version bigint not null default 0");
        createAccounts();
        String environment = environment();
        System.out.println(environment);

        List<Result> results = new ArrayList<>();
        for (int round = 1; round <= ROUNDS; round++) {
            for (Scenario scenario : Scenario.values()) {
                // 뒤에 실행한 전략이 유리하거나 불리하지 않도록 라운드마다 순서를 돌린다.
                List<TransferStrategy> order = new ArrayList<>(List.of(TransferStrategy.values()));
                Collections.rotate(order, round - 1);
                for (TransferStrategy strategy : order) {
                    Result result = measure(round, scenario, strategy);
                    results.add(result);
                    System.out.println(result.toConsole());
                }
            }
        }
        System.out.println("Report: " + writeReport(environment, results).toAbsolutePath());
    }

    private void createAccounts() {
        jdbc.update("""
                insert into member (email, password_hash, name, role, status, created_at)
                values ('bench@example.com', '-', 'bench', 'USER', 'ACTIVE', now(6))""");
        Long memberId = jdbc.queryForObject("select id from member where email = 'bench@example.com'", Long.class);
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < ACCOUNTS; i++) {
            rows.add(new Object[] {memberId, String.valueOf(100_000_000_000L + i), INITIAL_BALANCE, Long.MAX_VALUE / 2});
        }
        jdbc.batchUpdate("""
                insert into account (member_id, account_no, type, status, balance, daily_limit, created_at)
                values (?, ?, 'USER', 'ACTIVE', ?, ?, now(6))""", rows);
        firstAccountId = jdbc.queryForObject("select min(id) from account where type = 'USER'", Long.class);
    }

    private Result measure(int round, Scenario scenario, TransferStrategy strategy) throws Exception {
        reset();
        runFor(WARMUP_SECONDS, scenario, strategy);
        long deadlocksBefore = deadlocks();
        long start = System.nanoTime();
        List<Worker> workers = runFor(MEASURE_SECONDS, scenario, strategy);
        double seconds = (System.nanoTime() - start) / 1e9;
        long deadlocks = deadlocks() - deadlocksBefore;
        verifyLedger(scenario, strategy);

        long[] latencies = workers.stream().flatMapToLong(worker -> worker.latencies.stream()
                .mapToLong(Long::longValue)).sorted().toArray();
        return new Result(round, scenario, strategy, latencies.length / seconds,
                percentileMillis(latencies, 50), percentileMillis(latencies, 95), percentileMillis(latencies, 99),
                latencies.length, workers.stream().mapToLong(worker -> worker.retries).sum(),
                workers.stream().mapToLong(worker -> worker.failures).sum(), deadlocks);
    }

    /** 앞 측정에서 쌓인 원장이 다음 측정에 영향을 주지 않게 비운다. */
    private void reset() {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            try (var statement = connection.createStatement()) {
                statement.execute("set foreign_key_checks = 0");
                statement.execute("truncate table ledger_entry");
                statement.execute("truncate table ledger_transaction");
                statement.execute("set foreign_key_checks = 1");
            }
            return null;
        });
        jdbc.update("update account set balance = ?, version = 0 where type = 'USER'", INITIAL_BALANCE);
    }

    private List<Worker> runFor(int seconds, Scenario scenario, TransferStrategy strategy) throws Exception {
        long deadline = System.nanoTime() + seconds * 1_000_000_000L;
        List<Future<Worker>> futures = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(CONCURRENCY)) {
            for (int i = 0; i < CONCURRENCY; i++) {
                futures.add(pool.submit(() -> {
                    Worker worker = new Worker();
                    while (System.nanoTime() < deadline) {
                        worker.transferOnce(scenario, strategy);
                    }
                    return worker;
                }));
            }
            List<Worker> workers = new ArrayList<>();
            for (Future<Worker> future : futures) {
                workers.add(future.get());
            }
            return workers;
        }
    }

    private final class Worker {

        private final List<Long> latencies = new ArrayList<>();
        private long retries;
        private long failures;

        /** 응답 시간에는 재시도와 대기 시간을 모두 넣는다. 실패한 요청의 시간은 넣지 않고 건수로만 센다. */
        void transferOnce(Scenario scenario, TransferStrategy strategy) throws InterruptedException {
            long from = scenario.sender(firstAccountId, ACCOUNTS);
            long to = scenario.receiver(firstAccountId, ACCOUNTS, from);
            long start = System.nanoTime();
            for (int attempt = 0; ; attempt++) {
                try {
                    transaction.executeWithoutResult(status -> strategy.transfer(jdbc, from, to, AMOUNT));
                    latencies.add(System.nanoTime() - start);
                    return;
                } catch (ConcurrencyFailureException e) {
                    if (attempt == MAX_RETRIES) {
                        failures++;
                        return;
                    }
                    retries++;
                    Thread.sleep(ThreadLocalRandom.current().nextInt(1, MAX_BACKOFF_MILLIS));
                }
            }
        }
    }

    private void verifyLedger(Scenario scenario, TransferStrategy strategy) {
        long unbalanced = count("""
                select count(*) from (select transaction_id from ledger_entry group by transaction_id
                    having sum(if(side = 'DEBIT', amount, -amount)) <> 0) t""");
        long wrongBalance = count("""
                select count(*) from account a
                join (select account_id, max(id) last_id, sum(if(side = 'CREDIT', amount, -amount)) net
                      from ledger_entry group by account_id) s on s.account_id = a.id
                join ledger_entry e on e.id = s.last_id
                where a.type = 'USER' and (a.balance <> e.balance_after or a.balance <> %d + s.net)"""
                .formatted(INITIAL_BALANCE));
        if (unbalanced != 0 || wrongBalance != 0) {
            throw new IllegalStateException("LEDGER MISMATCH %s %s: unbalanced=%d, wrongBalance=%d"
                    .formatted(scenario, strategy, unbalanced, wrongBalance));
        }
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private long deadlocks() {
        return count("select count from information_schema.innodb_metrics where name = 'lock_deadlocks'");
    }

    private static double percentileMillis(long[] sorted, int percentile) {
        if (sorted.length == 0) {
            return Double.NaN;
        }
        int index = (int) Math.ceil(sorted.length * percentile / 100.0) - 1;
        return sorted[index] / 1e6;
    }

    private String environment() {
        return """
                - OS: %s %s, CPU threads: %d
                - Java: %s, MySQL: %s (Docker, default settings)
                - concurrency: %d, accounts: %d, warmup: %ds, measure: %ds, rounds: %d, max retries: %d"""
                .formatted(System.getProperty("os.name"), System.getProperty("os.version"),
                        Runtime.getRuntime().availableProcessors(), System.getProperty("java.version"),
                        jdbc.queryForObject("select version()", String.class),
                        CONCURRENCY, ACCOUNTS, WARMUP_SECONDS, MEASURE_SECONDS, ROUNDS, MAX_RETRIES);
    }

    private static Path writeReport(String environment, List<Result> results) throws IOException {
        StringBuilder report = new StringBuilder("# 락 전략 비교 측정 결과\n\n측정 시각: ")
                .append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm")))
                .append("\n\n## 측정 조건\n\n").append(environment)
                .append("\n\n## 요약 (라운드 중앙값)\n");
        for (Scenario scenario : Scenario.values()) {
            report.append("\n### ").append(scenario == Scenario.SPREAD ? "분산: 여러 계좌에 고르게" : "집중: 한 계좌로 몰림")
                    .append("\n\n| 전략 | 초당 성공 | p50 ms | p95 ms | p99 ms | 재시도 | 실패 | 데드락 |\n")
                    .append("| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |\n");
            for (TransferStrategy strategy : TransferStrategy.values()) {
                List<Result> rows = results.stream()
                        .filter(result -> result.scenario() == scenario && result.strategy() == strategy).toList();
                report.append("| %s | %.0f | %.1f | %.1f | %.1f | %.0f | %.0f | %.0f |\n".formatted(label(strategy),
                        median(rows.stream().mapToDouble(Result::throughput).toArray()),
                        median(rows.stream().mapToDouble(Result::p50).toArray()),
                        median(rows.stream().mapToDouble(Result::p95).toArray()),
                        median(rows.stream().mapToDouble(Result::p99).toArray()),
                        median(rows.stream().mapToDouble(Result::retries).toArray()),
                        median(rows.stream().mapToDouble(Result::failures).toArray()),
                        median(rows.stream().mapToDouble(Result::deadlocks).toArray())));
            }
        }
        report.append("\n모든 측정 뒤에 원장과 잔액을 대조했고 오차는 0원이었다.\n\n## 라운드별 원본\n\n```\n");
        results.forEach(result -> report.append(result.toConsole()).append('\n'));
        report.append("```\n");

        Path directory = Files.createDirectories(Path.of("build", "lock-benchmark"));
        String name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".md";
        return Files.writeString(directory.resolve(name), report);
    }

    private static String label(TransferStrategy strategy) {
        return switch (strategy) {
            case PESSIMISTIC -> "비관적 락";
            case OPTIMISTIC -> "낙관적 락";
            case CONDITIONAL -> "조건부 UPDATE";
        };
    }

    private static double median(double[] values) {
        Arrays.sort(values);
        int middle = values.length / 2;
        return values.length % 2 == 1 ? values[middle] : (values[middle - 1] + values[middle]) / 2;
    }

    private record Result(int round, Scenario scenario, TransferStrategy strategy, double throughput,
            double p50, double p95, double p99, long success, long retries, long failures, long deadlocks) {

        String toConsole() {
            return "round=%d %-6s %-11s tps=%7.1f p50=%7.1fms p95=%7.1fms p99=%7.1fms ok=%d retry=%d fail=%d deadlock=%d"
                    .formatted(round, scenario, strategy, throughput, p50, p95, p99,
                            success, retries, failures, deadlocks);
        }
    }
}
