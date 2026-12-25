package com.hanchi.crash;

import static org.assertj.core.api.Assertions.assertThat;

import com.hanchi.MoneyTest;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.time.Duration;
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
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 서버와 MySQL을 정말로 강제 종료한다. ./gradlew crashTest로만 실행한다. */
@Tag("crash")
class CrashTest {

    private static final int USERS = 10;
    private static final int CLIENTS = 32;
    /** 커밋한 직후, 응답하기 전에 죽는 경우까지 나오도록 여러 번 죽인다. */
    private static final int KILLS = 5;
    private static final int ACKED_PER_KILL = 300;
    private static final int ACCOUNTS = 100_000;
    private static final int SCHEDULES = 3_000;
    private static final Duration DATABASE_DOWN = Duration.ofSeconds(2);
    /** 서버가 DB 연결을 기다리는 시간(5초)보다 길게 꺼 둔다. */
    private static final Duration DATABASE_DOWN_LONG = Duration.ofSeconds(8);
    private CrashableMySql mysql;
    private JdbcClient jdbc;

    private record User(String token, String accountNo) {
    }

    private record Transfer(String key, int from, int to, long amount) {
    }

    @BeforeEach
    void startDatabase() throws IOException {
        mysql = new CrashableMySql();
        mysql.start();
        jdbc = mysql.jdbc();
    }

    @AfterEach
    void stopDatabase() {
        mysql.stop();
    }

    @Test
    @DisplayName("송금이 몰리는 중에 서버가 죽어도, 같은 키로 다시 보내면 모든 송금이 정확히 한 번만 된다")
    void killDuringTransfers() throws Exception {
        List<User> users = new ArrayList<>();
        Queue<Transfer> sent = new ConcurrentLinkedQueue<>();
        Map<String, String> acked = new ConcurrentHashMap<>();
        for (int kill = 1; kill <= KILLS; kill++) {
            try (ServerProcess server = ServerProcess.start(mysql)) {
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

        try (ServerProcess server = ServerProcess.start(mysql)) {
            resendAll(server, users, sent, acked);
        }
        System.out.printf("다시 켜고 %d건을 모두 재전송한 뒤 송금 %d건, 오차 0원%n", sent.size(), transferCount());
    }

    @Test
    @DisplayName("송금이 몰리는 중에 MySQL이 죽어도, 서버를 다시 켜지 않고 이어지며 모든 송금이 정확히 한 번만 된다")
    void killDatabaseDuringTransfers() throws Exception {
        List<User> users = new ArrayList<>();
        Queue<Transfer> sent = new ConcurrentLinkedQueue<>();
        Map<String, String> acked = new ConcurrentHashMap<>();
        Map<String, Integer> failed = new ConcurrentHashMap<>();
        AtomicLong slowestFailure = new AtomicLong();
        AtomicBoolean stopped = new AtomicBoolean();
        assertThat(jdbc.sql("select concat(@@innodb_flush_log_at_trx_commit, @@sync_binlog)")
                .query(String.class).single()).as("커밋할 때마다 디스크에 쓴다").isEqualTo("11");
        try (ServerProcess server = ServerProcess.start(mysql);
                ExecutorService clients = Executors.newFixedThreadPool(CLIENTS)) {
            while (users.size() < USERS) {
                users.add(createUser(server));
            }
            List<Future<?>> running = new ArrayList<>();
            for (int i = 0; i < CLIENTS; i++) {
                running.add(clients.submit(() -> {
                    while (!stopped.get()) {
                        Transfer transfer = randomTransfer();
                        sent.add(transfer);
                        long start = System.nanoTime();
                        HttpResponse<String> response = send(server, users, transfer);
                        if (response.statusCode() == 201) {
                            acked.put(transfer.key(), JsonPath.read(response.body(), "$.txNo"));
                        } else {
                            failed.put(transfer.key(), response.statusCode());
                            slowestFailure.accumulateAndGet(
                                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start), Math::max);
                        }
                    }
                    return null;
                }));
            }
            try {
                for (int kill = 1; kill <= KILLS; kill++) {
                    awaitAcked(acked, ACKED_PER_KILL, running);
                    mysql.kill();
                    Thread.sleep(kill == KILLS ? DATABASE_DOWN_LONG : DATABASE_DOWN);
                    mysql.restart();
                }
                awaitAcked(acked, ACKED_PER_KILL, running);
            } finally {
                stopped.set(true);
            }
            for (Future<?> client : running) {
                client.get();
            }

            long committed = transferCount();
            List<String> notProcessed = failed.keySet().stream().filter(key -> failed.get(key) == 503).toList();
            System.out.printf("MySQL 강제 종료 %d번. 보낸 요청 %d건, 성공 응답 %d건, 실패 응답 %d건(503 %d건, 이미 송금된 것 %d건), "
                            + "가장 늦은 실패 응답 %,dms%n",
                    KILLS, sent.size(), acked.size(), failed.size(), notProcessed.size(), committed - acked.size(),
                    slowestFailure.get());
            assertThat(failed.values()).as("처리하지 않았으면 503, 결과를 모르면 500").containsOnly(500, 503);
            assertThat(jdbc.sql("select count(*) from idempotency_key where idem_key in (:keys)")
                    .param("keys", notProcessed).query(Long.class).single()).as("503인데 송금된 요청").isZero();
            assertThat(slowestFailure.get()).as("DB가 꺼져 있어도 오래 붙잡지 않는다").isLessThan(12_000);
            assertThat(committed).as("성공으로 응답한 송금은 하나도 사라지지 않는다").isGreaterThanOrEqualTo(acked.size());
            assertLedgerConsistent();

            resendAll(server, users, sent, acked);
            System.out.printf("%d건을 모두 재전송한 뒤 송금 %d건, 오차 0원%n", sent.size(), transferCount());
        }
    }

    @Test
    @DisplayName("계좌 10만 개를 정산하는 중에 서버가 죽어도, 다시 켜면 이어서 끝내고 마감 잔액이 맞는다")
    void killDuringSettlement() throws Exception {
        LocalDate date = prepareSettlement();

        try (ServerProcess server = ServerProcess.start(mysql)) {
            await(() -> closedAccounts(date) >= ACCOUNTS / 5);
            server.kill();
        }
        long closedBeforeRestart = closedAccounts(date);
        assertThat(closedBeforeRestart).isBetween(ACCOUNTS / 5L, ACCOUNTS - 1L);
        assertThat(status(date)).isEqualTo("RUNNING");

        try (ServerProcess server = ServerProcess.start(mysql)) {
            await(() -> status(date).equals("COMPLETED"));
        }
        assertClosingsCorrect(date);
        List<Long> written = jdbc.sql("""
                select write_count from BATCH_STEP_EXECUTION where step_name = 'closeAccounts'
                order by step_execution_id""").query(Long.class).list();
        assertThat(written).hasSize(2);
        assertThat(written.getFirst()).isEqualTo(closedBeforeRestart);
        assertThat(written.stream().mapToLong(Long::longValue).sum()).as("누락과 중복 없음").isEqualTo(closedAccounts(date));
        System.out.printf("%d개를 마감한 뒤 강제 종료, 다시 켜고 남은 %d개만 처리, 불일치 0건%n",
                written.getFirst(), written.getLast());
    }

    @Test
    @DisplayName("계좌 10만 개를 정산하는 중에 MySQL이 두 번 죽어도, 서버를 다시 켜지 않고 스스로 다시 정산해 끝내고 마감 잔액이 맞는다")
    void killDatabaseDuringSettlement() throws Exception {
        LocalDate date = prepareSettlement();
        try (ServerProcess server = ServerProcess.start(mysql)) {
            for (int kill = 1; kill <= 2; kill++) {
                long target = ACCOUNTS * kill / 4L;
                await(() -> closedAccounts(date) >= target);
                mysql.kill();
                Thread.sleep(DATABASE_DOWN);
                mysql.restart();
                await(this::databaseUp);
                assertThat(closedAccounts(date)).as("정산 도중에 죽어야 의미가 있다").isBetween(target, ACCOUNTS - 1L);
            }
            await(() -> status(date).equals("COMPLETED"));
        }
        assertClosingsCorrect(date);
        List<String> steps = jdbc.sql("""
                select concat(s.status, ' ', s.write_count) from BATCH_STEP_EXECUTION s
                where s.step_name = 'closeAccounts' order by s.step_execution_id""").query(String.class).list();
        System.out.printf("정산 중 MySQL 강제 종료 2번. 시도별 마감한 계좌 %s, 불일치 0건%n", steps);
    }

    @Test
    @DisplayName("예약 송금을 보내는 중에 서버가 죽어도, 다시 켜면 남은 예약만 보내 모든 예약이 정확히 한 번씩 나간다")
    void killDuringScheduledTransfers() throws Exception {
        List<User> users = new ArrayList<>();
        try (ServerProcess server = ServerProcess.start(mysql)) {
            while (users.size() < USERS) {
                users.add(createUser(server));
            }
        }
        createDueSchedules(users);
        List<Long> doneAtKill = new ArrayList<>();
        for (int kill = 1; kill <= KILLS; kill++) {
            long target = (long) SCHEDULES * kill / (KILLS + 1);
            try (ServerProcess server = ServerProcess.start(mysql)) {
                await(() -> transferCount() >= target);
                server.kill();
            }
            doneAtKill.add(transferCount());
            assertThat(transferCount()).as("보내는 도중에 죽어야 의미가 있다").isLessThan(SCHEDULES);
            assertSchedulesConsistent();
        }
        try (ServerProcess server = ServerProcess.start(mysql)) {
            await(() -> activeSchedules() == 0);
        }
        assertAllSchedulesSentOnce(users);
        System.out.printf("예약 %d건을 보내는 중 서버 강제 종료 %d번(그때까지 %s건). 최종 송금 %d건, 오차 0원%n",
                SCHEDULES, KILLS, doneAtKill, transferCount());
    }

    @Test
    @DisplayName("예약 송금을 보내는 중에 MySQL이 죽어도, 서버를 다시 켜지 않고 이어서 모든 예약을 정확히 한 번씩 보낸다")
    void killDatabaseDuringScheduledTransfers() throws Exception {
        List<User> users = new ArrayList<>();
        try (ServerProcess server = ServerProcess.start(mysql)) {
            while (users.size() < USERS) {
                users.add(createUser(server));
            }
            createDueSchedules(users);
            List<Long> doneAtKill = new ArrayList<>();
            for (int kill = 1; kill <= KILLS; kill++) {
                long target = (long) SCHEDULES * kill / (KILLS + 1);
                await(() -> transferCount() >= target);
                mysql.kill();
                Thread.sleep(DATABASE_DOWN);
                mysql.restart();
                await(this::databaseUp);
                doneAtKill.add(transferCount());
                assertThat(transferCount()).as("보내는 도중에 죽어야 의미가 있다").isLessThan(SCHEDULES);
            }
            await(() -> activeSchedules() == 0);
            System.out.printf("예약 %d건을 보내는 중 MySQL 강제 종료 %d번(그때까지 %s건). 최종 송금 %d건, 오차 0원%n",
                    SCHEDULES, KILLS, doneAtKill, transferCount());
        }
        assertAllSchedulesSentOnce(users);
    }

    /** 가맹점이 보낸 결제와, 응답을 받았으면 그 거래번호 */
    private record Order(String id, int payer, long amount, AtomicReference<String> txNo) {
    }

    @Test
    @DisplayName("결제와 환불이 몰리는 중에 서버가 죽어도, 가맹점이 물어보고 막고 다시 환불하면 돈과 주문이 모두 맞는다")
    void killDuringPayments() throws Exception {
        List<User> users = new ArrayList<>();
        List<String> cards = new ArrayList<>();
        String apiKey = null;
        Queue<Order> orders = new ConcurrentLinkedQueue<>();
        Map<String, Order> refunds = new ConcurrentHashMap<>();
        AtomicLong acked = new AtomicLong();
        for (int kill = 1; kill <= KILLS; kill++) {
            try (ServerProcess server = ServerProcess.start(mysql)) {
                while (users.size() < USERS) {
                    User user = createUser(server);
                    users.add(user);
                    cards.add(JsonPath.read(server.send("POST", "/api/v1/accounts/" + user.accountNo() + "/card",
                            user.token(), null, null).body(), "$.cardNo"));
                }
                if (apiKey == null) {
                    apiKey = createMerchant(server, users.getFirst());
                }
                payUntilKilled(server, apiKey, cards, orders, refunds, acked, (long) kill * ACKED_PER_KILL);
            }
        }
        long lostPayments = orders.stream().filter(order -> order.txNo().get() == null).count();
        assertThat(lostPayments).as("응답을 못 받은 결제가 있어야 의미가 있다").isPositive();
        assertPaymentsConsistent();

        long[] expected = new long[USERS];
        Arrays.fill(expected, 1_000_000);
        int foundPaid = 0;
        try (ServerProcess server = ServerProcess.start(mysql)) {
            for (Order order : orders) {
                String path = "/api/v1/payments/" + order.id();
                String found = server.send("GET", path, apiKey, null, null).body();
                boolean paid = JsonPath.read(found, "$.status").equals("APPROVED");
                boolean blocked = JsonPath.read(server.send("POST", path + "/block", apiKey, null, "{}").body(), "$.blocked");
                assertThat(blocked).as("승인한 결제만 막을 수 없다").isNotEqualTo(paid);
                // 막은 뒤 늦게 도착한 요청
                HttpResponse<String> late = approve(server, apiKey, cards, order);
                assertThat(JsonPath.<String>read(late.body(), "$.outcome")).isEqualTo(paid ? "APPROVED" : "DECLINED");
                if (order.txNo().get() != null) {
                    assertThat(JsonPath.<String>read(found, "$.pgTxId")).as("응답한 결제는 사라지지 않는다")
                            .isEqualTo(order.txNo().get());
                } else if (paid) {
                    foundPaid++;
                }
                expected[order.payer()] -= paid ? order.amount() : 0;
            }
            for (Map.Entry<String, Order> refund : refunds.entrySet()) {
                Order order = refund.getValue();
                assertThat(JsonPath.<Boolean>read(
                        refund(server, apiKey, order, refund.getKey()).body(), "$.done")).isTrue();
                expected[order.payer()] += order.amount();
            }
        }
        for (int i = 0; i < USERS; i++) {
            assertThat(jdbc.sql("select balance from account where account_no = ?").param(users.get(i).accountNo())
                    .query(Long.class).single()).isEqualTo(expected[i]);
        }
        assertThat(jdbc.sql("select count(*) from payment_refund").query(Long.class).single())
                .isEqualTo(refunds.size());
        assertPaymentsConsistent();
        System.out.printf("결제 중 서버 강제 종료 %d번. 결제 %d건 중 응답 못 받음 %d건(이 중 %d건은 이미 결제됨), 환불 %d건, 오차 0원%n",
                KILLS, orders.size(), lostPayments, foundPaid, refunds.size());
    }

    private static void payUntilKilled(ServerProcess server, String apiKey, List<String> cards, Queue<Order> orders,
            Map<String, Order> refunds, AtomicLong acked, long killAt) throws Exception {
        List<Future<?>> running = new ArrayList<>();
        AtomicBoolean stopped = new AtomicBoolean();
        try (ExecutorService clients = Executors.newFixedThreadPool(CLIENTS)) {
            for (int i = 0; i < CLIENTS; i++) {
                running.add(clients.submit(() -> {
                    ThreadLocalRandom random = ThreadLocalRandom.current();
                    while (!stopped.get()) {
                        Order order = new Order(UUID.randomUUID().toString(), random.nextInt(USERS),
                                1 + random.nextInt(100), new AtomicReference<>());
                        orders.add(order);
                        try {
                            HttpResponse<String> response = approve(server, apiKey, cards, order);
                            assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
                            order.txNo().set(JsonPath.read(response.body(), "$.pgTxId"));
                            acked.incrementAndGet();
                            if (random.nextBoolean()) {
                                String key = "cancel:" + order.id();
                                refunds.put(key, order);
                                refund(server, apiKey, order, key);
                            }
                        } catch (IOException e) {
                            return null; // 서버가 죽어 결과를 받지 못했다.
                        }
                    }
                    return null;
                }));
            }
            while (acked.get() < killAt && running.stream().noneMatch(Future::isDone)) {
                Thread.sleep(1);
            }
            server.kill();
            stopped.set(true);
            for (Future<?> client : running) {
                client.get();
            }
        }
    }

    private String createMerchant(ServerProcess server, User owner) throws Exception {
        jdbc.sql("update member set role = 'ADMIN' where id = (select member_id from account where account_no = ?)")
                .param(owner.accountNo()).update();
        String email = jdbc.sql("select email from member where role = 'ADMIN'").query(String.class).single();
        String admin = JsonPath.read(server.send("POST", "/api/v1/auth/login", null, null,
                "{\"email\": \"%s\", \"password\": \"passw0rd!\"}".formatted(email)).body(), "$.accessToken");
        return JsonPath.read(server.send("POST", "/api/v1/admin/merchants", admin, null,
                "{\"name\": \"가게\", \"payoutAccountNo\": \"%s\"}".formatted(owner.accountNo())).body(), "$.apiKey");
    }

    private static HttpResponse<String> approve(ServerProcess server, String apiKey, List<String> cards, Order order)
            throws IOException, InterruptedException {
        return server.send("POST", "/api/v1/payments/approve", apiKey, null,
                "{\"orderId\": \"%s\", \"amount\": %d, \"cardNumber\": \"%s\"}"
                        .formatted(order.id(), order.amount(), cards.get(order.payer())));
    }

    private static HttpResponse<String> refund(ServerProcess server, String apiKey, Order order, String key)
            throws IOException, InterruptedException {
        return server.send("POST", "/api/v1/refunds", apiKey, null,
                "{\"orderId\": \"%s\", \"pgTxId\": \"%s\", \"amount\": %d, \"refundKey\": \"%s\"}"
                        .formatted(order.id(), order.txNo().get(), order.amount(), key));
    }

    /** 돈만 빠지고 결제나 환불이 저장되지 않은 것, 그 반대인 것이 없는지 확인한다. */
    private void assertPaymentsConsistent() {
        assertThat(jdbc.sql("""
                select count(*) from ledger_transaction t left join payment p on p.transaction_id = t.id
                    left join payment_refund r on r.transaction_id = t.id
                where (t.type = 'PAYMENT' and (p.id is null or p.amount <> t.amount))
                   or (t.type = 'REFUND' and (r.id is null or r.amount <> t.amount))""")
                .query(Long.class).single()).as("장부에만 있는 결제와 환불").isZero();
        assertThat(jdbc.sql("""
                select count(*) from payment p where p.refunded_amount <>
                    (select coalesce(sum(r.amount), 0) from payment_refund r where r.payment_id = p.id)""")
                .query(Long.class).single()).as("환불 합계가 다른 결제").isZero();
        assertLedgerConsistent();
    }

    /** 이미 보낼 때가 된 예약을 만든다. i번째 예약은 i % 10번 회원이 다음 번호 회원에게 1 + i % 100원을 보낸다. */
    private void createDueSchedules(List<User> users) {
        List<Long> accounts = users.stream().map(user -> jdbc.sql("select id from account where account_no = ?")
                .param(user.accountNo()).query(Long.class).single()).toList();
        StringBuilder values = new StringBuilder();
        for (int i = 0; i < SCHEDULES; i++) {
            values.append(i == 0 ? "" : ",").append(
                    "((select member_id from account where id = %1$d), %1$d, %2$d, %3$d, 'ONCE', 'ACTIVE', @t, @t, @t, @t)"
                            .formatted(accounts.get(i % USERS), accounts.get((i + 1) % USERS), 1 + i % 100));
        }
        jdbc.sql(("""
                insert into scheduled_transfer (member_id, from_account_id, to_account_id, amount, repeat_type, status,
                    first_run_at, next_run_at, next_attempt_at, created_at) values """ + " " + values)
                .replace("@t", "'" + LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusMinutes(1).withNano(0) + "'")).update();
    }

    private void assertAllSchedulesSentOnce(List<User> users) {
        assertThat(transferCount()).isEqualTo(SCHEDULES);
        assertSchedulesConsistent();
        long[] expected = new long[USERS];
        Arrays.fill(expected, 1_000_000);
        for (int i = 0; i < SCHEDULES; i++) {
            expected[i % USERS] -= 1 + i % 100;
            expected[(i + 1) % USERS] += 1 + i % 100;
        }
        for (int i = 0; i < USERS; i++) {
            assertThat(jdbc.sql("select balance from account where account_no = ?").param(users.get(i).accountNo())
                    .query(Long.class).single()).isEqualTo(expected[i]);
        }
    }

    /** 송금만 남거나 예약의 결과만 남은 것이 없는지 확인한다. */
    private void assertSchedulesConsistent() {
        assertThat(jdbc.sql("select count(*) from scheduled_transfer_run where transaction_id is not null")
                .query(Long.class).single()).as("보냈다고 기록한 예약 수 = 송금 수").isEqualTo(transferCount());
        assertThat(jdbc.sql("""
                select count(*) from scheduled_transfer s left join scheduled_transfer_run r on r.schedule_id = s.id
                left join ledger_transaction t on t.id = r.transaction_id
                where (s.status = 'ENDED') <> (r.id is not null)
                   or (r.id is not null and (t.id is null or t.amount <> s.amount
                       or t.from_account_id <> s.from_account_id or t.to_account_id <> s.to_account_id))""")
                .query(Long.class).single()).as("예약과 다르게 나간 송금").isZero();
        assertLedgerConsistent();
    }

    private long activeSchedules() {
        return jdbc.sql("select count(*) from scheduled_transfer where status = 'ACTIVE'").query(Long.class).single();
    }

    /** 보낸 요청을 모두 같은 키로 다시 보내고, 송금마다 정확히 한 번씩만 반영됐는지 확인한다. */
    private void resendAll(ServerProcess server, List<User> users, Queue<Transfer> sent, Map<String, String> acked)
            throws Exception {
        long[] expected = new long[USERS];
        Arrays.fill(expected, 1_000_000);
        for (Transfer transfer : sent) {
            HttpResponse<String> response = send(server, users, transfer);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
            if (acked.containsKey(transfer.key())) {
                assertThat(JsonPath.<String>read(response.body(), "$.txNo")).isEqualTo(acked.get(transfer.key()));
            }
            expected[transfer.from()] -= transfer.amount();
            expected[transfer.to()] += transfer.amount();
        }
        assertThat(transferCount()).isEqualTo(sent.size());
        for (int i = 0; i < USERS; i++) {
            assertThat(jdbc.sql("select balance from account where account_no = ?").param(users.get(i).accountNo())
                    .query(Long.class).single()).isEqualTo(expected[i]);
        }
        assertLedgerConsistent();
    }

    /** 어제 충전한 계좌 10만 개를 만들고 정산할 날짜를 돌려준다. */
    private LocalDate prepareSettlement() throws Exception {
        try (ServerProcess server = ServerProcess.start(mysql)) {
            server.kill(); // 테이블만 만든다.
        }
        LocalDate date = LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusMinutes(30).toLocalDate().minusDays(1);
        createChargedAccounts(date);
        return date;
    }

    private void assertClosingsCorrect(LocalDate date) {
        assertThat(jdbc.sql("""
                select count(*) from account a left join account_daily_balance b
                    on b.account_id = a.id and b.business_date = ?
                where a.type = 'USER' and a.created_at < ? and (b.closing is null or b.closing <> a.balance)""")
                .param(date).param(date.plusDays(1)).query(Long.class).single()).as("마감 잔액이 다른 계좌").isZero();
        assertThat(jdbc.sql("select count(*) from reconciliation_diff").query(Long.class).single()).isZero();
    }

    private static void awaitAcked(Map<String, String> acked, int more, List<Future<?>> clients)
            throws InterruptedException {
        int target = acked.size() + more;
        await(() -> acked.size() >= target || clients.stream().anyMatch(Future::isDone));
    }

    private boolean databaseUp() {
        try {
            return jdbc.sql("select 1").query(Integer.class).single() == 1;
        } catch (DataAccessException e) {
            return false;
        }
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
    private void createChargedAccounts(LocalDate date) {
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

    private long transferCount() {
        return jdbc.sql("select count(*) from ledger_transaction where type = 'TRANSFER'").query(Long.class).single();
    }

    private long closedAccounts(LocalDate date) {
        return jdbc.sql("select count(*) from account_daily_balance where business_date = ?")
                .param(date).query(Long.class).single();
    }

    private String status(LocalDate date) {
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

    private void assertLedgerConsistent() {
        assertThat(jdbc.sql("""
                select count(*) from (select transaction_id from ledger_entry group by transaction_id
                    having sum(if(side = 'DEBIT', amount, -amount)) <> 0) t""").query(Long.class).single())
                .as("차변과 대변이 다른 거래").isZero();
        assertThat(jdbc.sql("""
                select count(*) from account a where a.type = 'USER' and a.balance <> coalesce(
                    (select sum(if(e.side = 'CREDIT', e.amount, -e.amount)) from ledger_entry e
                     where e.account_id = a.id), 0)""").query(Long.class).single())
                .as("잔액이 원장과 다른 계좌").isZero();
        assertThat(jdbc.sql(MoneyTest.MISSING_NOTIFICATIONS).query(Long.class).single())
                .as("송금은 됐는데 알림이 없는 거래").isZero();
        assertThat(jdbc.sql("select count(*) from notification").query(Long.class).single())
                .as("알림 수 = 송금, 결제, 환불 수. 처리되지 않은 알림이 없다").isEqualTo(jdbc.sql(
                        "select count(*) from ledger_transaction where type in ('TRANSFER', 'PAYMENT', 'REFUND')")
                        .query(Long.class).single());
    }
}
