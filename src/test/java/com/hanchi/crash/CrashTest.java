package com.hanchi.crash;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mysql.MySQLContainer;

/** 서버 프로세스를 정말로 강제 종료한다. ./gradlew crashTest로만 실행한다. */
@Tag("crash")
class CrashTest {

    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");
    private static final int USERS = 10;
    private static final int CLIENTS = 32;
    /** 커밋한 직후, 응답하기 전에 죽는 경우까지 나오도록 여러 번 죽인다. */
    private static final int KILLS = 5;
    private static final int ACKED_PER_KILL = 300;
    private static final int ACCOUNTS = 100_000;
    private static JdbcClient jdbc;

    private record User(String token, String accountNo) {
    }

    private record Transfer(String key, int from, int to, long amount) {
    }

    @BeforeAll
    static void startDatabase() {
        MYSQL.start();
        jdbc = JdbcClient.create(new DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()));
    }

    @Test
    @DisplayName("송금이 몰리는 중에 서버가 죽어도, 같은 키로 다시 보내면 모든 송금이 정확히 한 번만 된다")
    void killDuringTransfers() throws Exception {
        List<User> users = new ArrayList<>();
        Queue<Transfer> sent = new ConcurrentLinkedQueue<>();
        Map<String, String> acked = new ConcurrentHashMap<>();
        for (int kill = 1; kill <= KILLS; kill++) {
            try (ServerProcess server = ServerProcess.start(MYSQL)) {
                while (users.size() < USERS) {
                    users.add(createUser(server));
                }
                transferUntilKilled(server, users, sent, acked, kill * ACKED_PER_KILL);
            }
        }
        long committed = transferCount();
        System.out.printf("강제 종료 %d번. 보낸 요청 %d건, 응답 받음 %d건, 응답 못 받음 %d건(이 중 %d건은 이미 송금됨)%n",
                KILLS, sent.size(), acked.size(), sent.size() - acked.size(), committed - acked.size());
        assertThat(sent.size()).as("응답을 못 받은 요청이 있어야 의미가 있다").isGreaterThan(acked.size());
        assertThat(committed).as("응답한 송금은 하나도 사라지지 않는다").isGreaterThanOrEqualTo(acked.size());
        assertLedgerConsistent();

        long[] expected = new long[USERS];
        Arrays.fill(expected, 1_000_000);
        try (ServerProcess server = ServerProcess.start(MYSQL)) {
            for (Transfer transfer : sent) {
                HttpResponse<String> response = send(server, users, transfer);
                assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
                if (acked.containsKey(transfer.key())) {
                    assertThat(JsonPath.<String>read(response.body(), "$.txNo")).isEqualTo(acked.get(transfer.key()));
                }
                expected[transfer.from()] -= transfer.amount();
                expected[transfer.to()] += transfer.amount();
            }
        }
        assertThat(transferCount()).isEqualTo(sent.size());
        for (int i = 0; i < USERS; i++) {
            assertThat(jdbc.sql("select balance from account where account_no = ?").param(users.get(i).accountNo())
                    .query(Long.class).single()).isEqualTo(expected[i]);
        }
        assertLedgerConsistent();
        System.out.printf("다시 켜고 %d건을 모두 재전송한 뒤 송금 %d건, 오차 0원%n", sent.size(), transferCount());
    }

    @Test
    @DisplayName("계좌 10만 개를 정산하는 중에 서버가 죽어도, 다시 켜면 이어서 끝내고 마감 잔액이 맞는다")
    void killDuringSettlement() throws Exception {
        try (ServerProcess server = ServerProcess.start(MYSQL)) {
            server.kill(); // 테이블만 만든다.
        }
        LocalDate date = LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusMinutes(30).toLocalDate().minusDays(1);
        createChargedAccounts(date);

        try (ServerProcess server = ServerProcess.start(MYSQL)) {
            await(() -> closedAccounts(date) >= ACCOUNTS / 5);
            server.kill();
        }
        long closedBeforeRestart = closedAccounts(date);
        assertThat(closedBeforeRestart).isBetween(ACCOUNTS / 5L, ACCOUNTS - 1L);
        assertThat(status(date)).isEqualTo("RUNNING");

        try (ServerProcess server = ServerProcess.start(MYSQL)) {
            await(() -> status(date).equals("COMPLETED"));
        }
        assertThat(jdbc.sql("""
                select count(*) from account a left join account_daily_balance b
                    on b.account_id = a.id and b.business_date = ?
                where a.type = 'USER' and a.created_at < ? and (b.closing is null or b.closing <> a.balance)""")
                .param(date).param(date.plusDays(1)).query(Long.class).single()).as("마감 잔액이 다른 계좌").isZero();
        assertThat(jdbc.sql("select count(*) from reconciliation_diff").query(Long.class).single()).isZero();
        List<Long> written = jdbc.sql("""
                select write_count from BATCH_STEP_EXECUTION where step_name = 'closeAccounts'
                order by step_execution_id""").query(Long.class).list();
        assertThat(written).hasSize(2);
        assertThat(written.getFirst()).isEqualTo(closedBeforeRestart);
        assertThat(written.stream().mapToLong(Long::longValue).sum()).as("누락과 중복 없음").isEqualTo(closedAccounts(date));
        System.out.printf("%d개를 마감한 뒤 강제 종료, 다시 켜고 남은 %d개만 처리, 불일치 0건%n",
                written.getFirst(), written.getLast());
    }

    private static void transferUntilKilled(ServerProcess server, List<User> users, Queue<Transfer> sent,
            Map<String, String> acked, int killAt) throws Exception {
        AtomicBoolean stopped = new AtomicBoolean();
        List<Future<?>> running = new ArrayList<>();
        try (ExecutorService clients = Executors.newFixedThreadPool(CLIENTS)) {
            for (int i = 0; i < CLIENTS; i++) {
                running.add(clients.submit(() -> {
                    while (!stopped.get()) {
                        Transfer transfer = randomTransfer();
                        sent.add(transfer);
                        try {
                            HttpResponse<String> response = send(server, users, transfer);
                            assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
                            acked.put(transfer.key(), JsonPath.read(response.body(), "$.txNo"));
                        } catch (IOException e) {
                            return null; // 서버가 죽어 결과를 받지 못했다.
                        }
                    }
                    return null;
                }));
            }
            while (acked.size() < killAt && running.stream().noneMatch(Future::isDone)) {
                Thread.sleep(1);
            }
            server.kill();
            stopped.set(true);
            for (Future<?> client : running) {
                client.get();
            }
        }
    }

    private static User createUser(ServerProcess server) throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        String login = "{\"email\": \"%s\", \"password\": \"passw0rd!\"".formatted(email);
        server.send("POST", "/api/v1/members", null, null, login + ", \"name\": \"김한치\"}");
        String token = JsonPath.read(
                server.send("POST", "/api/v1/auth/login", null, null, login + "}").body(), "$.accessToken");
        String accountNo = JsonPath.read(
                server.send("POST", "/api/v1/accounts", token, null, null).body(), "$.accountNo");
        assertThat(server.send("POST", "/api/v1/charges", token, UUID.randomUUID().toString(),
                "{\"accountNo\": \"%s\", \"amount\": 1000000}".formatted(accountNo)).statusCode()).isEqualTo(201);
        return new User(token, accountNo);
    }

    private static Transfer randomTransfer() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int from = random.nextInt(USERS);
        int to = (from + 1 + random.nextInt(USERS - 1)) % USERS;
        return new Transfer(UUID.randomUUID().toString(), from, to, 1 + random.nextInt(100));
    }

    private static HttpResponse<String> send(ServerProcess server, List<User> users, Transfer transfer)
            throws IOException, InterruptedException {
        User from = users.get(transfer.from());
        return server.send("POST", "/api/v1/transfers", from.token(), transfer.key(), """
                {"fromAccountNo": "%s", "toAccountNo": "%s", "amount": %d}""".formatted(
                from.accountNo(), users.get(transfer.to()).accountNo(), transfer.amount()));
    }

    /** 계좌마다 1,000원 이상을 한 번씩 충전한 원장을 만든다. */
    private static void createChargedAccounts(LocalDate date) {
        jdbc.sql("""
                insert into member (email, password_hash, name, role, status, created_at)
                values ('settlement@example.com', '-', '정산', 'USER', 'ACTIVE', :date)""").param("date", date).update();
        jdbc.sql("""
                insert into account (member_id, account_no, type, status, balance, daily_limit, created_at)
                select (select id from member where email = 'settlement@example.com'),
                       900000000000 + n, 'USER', 'ACTIVE', 1000 + n, 3000000, :date
                from (select a.d + b.d * 10 + c.d * 100 + d.d * 1000 + e.d * 10000 as n
                      from (%1$s) a, (%1$s) b, (%1$s) c, (%1$s) d, (%1$s) e) numbers order by n"""
                .formatted("select 0 d union all select 1 union all select 2 union all select 3 union all select 4 "
                        + "union all select 5 union all select 6 union all select 7 union all select 8 union all select 9"))
                .param("date", date).update();
        String accounts = " from account a join account c on c.type = 'SYSTEM_CASH' where a.account_no like '9000%' order by a.id";
        jdbc.sql("""
                insert into ledger_transaction
                    (tx_no, type, from_account_id, to_account_id, amount, fee, business_date, created_at)
                select concat('CRASH', a.account_no), 'CHARGE', c.id, a.id, a.balance, 0, :date, :date""" + accounts)
                .param("date", date).update();
        for (String entry : List.of("t.from_account_id, 'DEBIT', t.amount, null", "t.to_account_id, 'CREDIT', t.amount, t.amount")) {
            jdbc.sql("""
                    insert into ledger_entry
                        (transaction_id, account_id, side, amount, balance_after, business_date, created_at)
                    select t.id, %s, :date, :date from ledger_transaction t where t.tx_no like 'CRASH%%'"""
                    .formatted(entry)).param("date", date).update();
        }
    }

    private static long transferCount() {
        return jdbc.sql("select count(*) from ledger_transaction where type = 'TRANSFER'").query(Long.class).single();
    }

    private static long closedAccounts(LocalDate date) {
        return jdbc.sql("select count(*) from account_daily_balance where business_date = ?")
                .param(date).query(Long.class).single();
    }

    private static String status(LocalDate date) {
        return jdbc.sql("select status from daily_settlement where business_date = ?")
                .param(date).query(String.class).optional().orElse("NONE");
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 12_000; i++) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(10);
        }
        throw new AssertionError("2분 안에 끝나지 않았습니다.");
    }

    private static void assertLedgerConsistent() {
        assertThat(jdbc.sql("""
                select count(*) from (select transaction_id from ledger_entry group by transaction_id
                    having sum(if(side = 'DEBIT', amount, -amount)) <> 0) t""").query(Long.class).single())
                .as("차변과 대변이 다른 거래").isZero();
        assertThat(jdbc.sql("""
                select count(*) from account a where a.type = 'USER' and a.balance <> coalesce(
                    (select sum(if(e.side = 'CREDIT', e.amount, -e.amount)) from ledger_entry e
                     where e.account_id = a.id), 0)""").query(Long.class).single())
                .as("잔액이 원장과 다른 계좌").isZero();
    }
}
