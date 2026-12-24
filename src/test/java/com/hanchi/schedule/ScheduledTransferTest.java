package com.hanchi.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.MoneyTest;
import com.hanchi.account.AccountRepository;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.AccountGate;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.notification.Notifier;
import com.hanchi.transfer.ChargeRequest;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class ScheduledTransferTest extends MoneyTest {

    private static final String PATH = "/api/v1/scheduled-transfers";
    private static final ZoneId KST = TimeConfig.KST;
    private static final LocalDate TODAY = LocalDate.now(KST);

    @Autowired
    ScheduledTransferService service;

    @Autowired
    ScheduledTransferRepository repository;

    @Autowired
    ScheduledTransferRunRepository runRepository;

    @Autowired
    AccountGate accountGate;

    @Autowired
    LockRetry lockRetry;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    Notifier notifier;

    private User from;
    private User to;

    @BeforeEach
    void users() {
        // 다른 테스트가 남긴 예약이 함께 실행되지 않게 한다.
        jdbc.sql("update scheduled_transfer set status = 'CANCELED' where status = 'ACTIVE'").update();
        from = user("김한치", 100_000);
        to = user("홍길동", 0);
    }

    @Test
    @DisplayName("예약한 시각이 되기 전에는 보내지 않고, 되면 한 번만 보낸다")
    void once() throws Exception {
        LocalDateTime at = TODAY.plusDays(1).atTime(9, 0);
        Long id = schedule(RepeatType.ONCE, 30_000, at);
        getAs(from, PATH)
                .andExpect(jsonPath("$.schedules[0].scheduleId").value(id))
                .andExpect(jsonPath("$.schedules[0].receiverName").value("홍*동"))
                .andExpect(jsonPath("$.schedules[0].nextRunAt").value(at + ":00+09:00"))
                .andExpect(jsonPath("$.schedules[0].retryAt").isEmpty())
                .andExpect(jsonPath("$.runs").isEmpty());

        runAt(at.minusSeconds(1));
        assertThat(balance(to)).isZero();

        runAt(at);
        runAt(at.plusMinutes(1));
        assertThat(balance(from)).isEqualTo(70_000);
        assertThat(balance(to)).isEqualTo(30_000);
        getAs(from, PATH)
                .andExpect(jsonPath("$.schedules").isEmpty())
                .andExpect(jsonPath("$.runs.length()").value(1))
                .andExpect(jsonPath("$.runs[0].txNo").isNotEmpty())
                .andExpect(jsonPath("$.runs[0].failureReason").isEmpty());
        getAs(to, PATH).andExpect(jsonPath("$.runs").isEmpty());
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("31일 자동이체는 31일이 없는 달에는 말일에, 다음 달에는 다시 31일에 보낸다")
    void monthly() {
        Long id = schedule(RepeatType.MONTHLY, 1_000, TODAY.plusDays(1).atTime(9, 0));
        moveTo(id, LocalDateTime.of(2027, 1, 31, 9, 0));

        for (String day : List.of("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30")) {
            LocalDateTime at = LocalDate.parse(day).atTime(9, 0);
            assertThat(nextRunAt(id)).isEqualTo(at);
            runAt(at);
        }
        assertThat(nextRunAt(id)).isEqualTo(LocalDateTime.of(2027, 5, 31, 9, 0));
        assertThat(runs(id)).containsExactly("SENT", "SENT", "SENT", "SENT");
        assertThat(balance(to)).isEqualTo(4_000);
    }

    @Test
    @DisplayName("서버가 꺼져 늦었어도 하루까지는 보내고, 하루를 넘기면 보내지 않고 실패로 알린다")
    void late() throws Exception {
        LocalDateTime at = TODAY.plusDays(1).atTime(9, 0);
        Long onLimit = schedule(RepeatType.ONCE, 1_000, at);
        runAt(at.plusDays(1));
        assertThat(runs(onLimit)).containsExactly("SENT");

        Long tooLate = schedule(RepeatType.ONCE, 1_000, at);
        runAt(at.plusDays(1).plusSeconds(1));
        runAt(at.plusDays(1).plusSeconds(11));
        assertThat(runs(tooLate)).containsExactly("SCHEDULE_MISSED");
        assertThat(scheduleStatus(tooLate)).isEqualTo("ENDED");
        assertThat(balance(to)).isEqualTo(1_000);
        getAs(from, PATH).andExpect(jsonPath("$.runs[0].failureReason")
                .value("보낼 시각보다 하루 넘게 늦어져 보내지 않았습니다."));
        assertThat(jdbc.sql("select body from notification where member_id = ?").param(from.id())
                .query(String.class).list()).singleElement().asString()
                .contains("하루 넘게 늦어져", "%d월 %d일에 보낼 돈".formatted(at.getMonthValue(), at.getDayOfMonth()));
    }

    @Test
    @DisplayName("다시 시도하기를 기다리다 서버가 꺼져 하루를 넘겨도 보내지 않는다")
    void lateWhileRetrying() {
        LocalDateTime at = TODAY.plusDays(1).atTime(9, 0);
        Long id = schedule(RepeatType.ONCE, 150_000, at);
        runAt(at);
        chargeService.charge(from.id(), newKey(), new ChargeRequest(from.accountNo(), 50_000L));
        runAt(at.plusDays(2));
        assertThat(runs(id)).containsExactly("SCHEDULE_MISSED");
        assertThat(balance(to)).isZero();
    }

    @Test
    @DisplayName("자동이체가 여러 달을 놓쳤으면 하루 넘게 늦은 회차만 실패하고, 다음 회차부터 다시 보낸다")
    void missedMonths() {
        Long id = schedule(RepeatType.MONTHLY, 1_000, TODAY.plusDays(1).atTime(9, 0));
        moveTo(id, LocalDateTime.of(2027, 1, 10, 9, 0));

        LocalDateTime restarted = LocalDateTime.of(2027, 3, 10, 15, 0);
        for (int i = 0; i < 5; i++) {
            runAt(restarted.plusSeconds(10 * i));
        }
        assertThat(runs(id)).containsExactly("SCHEDULE_MISSED", "SCHEDULE_MISSED", "SENT");
        assertThat(balance(to)).isEqualTo(1_000);
        assertThat(nextRunAt(id)).isEqualTo(LocalDateTime.of(2027, 4, 10, 9, 0));
    }

    @Test
    @DisplayName("잔액이 부족하면 다음 정각에 다시 시도하고, 그 사이 충전하면 보낸다")
    void retryUntilCharged() throws Exception {
        LocalDateTime at = TODAY.plusDays(1).atTime(9, 0);
        Long id = schedule(RepeatType.ONCE, 150_000, at);
        runAt(at.plusSeconds(3));
        getAs(from, PATH)
                .andExpect(jsonPath("$.schedules[0].retryAt").value(at.plusHours(1) + ":00+09:00"))
                .andExpect(jsonPath("$.schedules[0].retryReason").value("잔액이 부족합니다."))
                .andExpect(jsonPath("$.runs").isEmpty());

        chargeService.charge(from.id(), newKey(), new ChargeRequest(from.accountNo(), 50_000L));
        runAt(at.plusMinutes(59));
        assertThat(balance(to)).isZero();
        runAt(at.plusHours(1));
        assertThat(balance(to)).isEqualTo(150_000);
        assertThat(balance(from)).isZero();
        assertThat(runs(id)).containsExactly("SENT");
        assertThat(notifications(from)).containsExactly("SCHEDULE_DELAYED 홍*동 님에게 150,000원을 보내지 못했습니다(예약 송금). "
                + "잔액이 부족합니다. 오늘 자정 전까지 매시 정각에 다시 시도합니다.");
        assertThat(notifications(to)).containsExactly("TRANSFER_RECEIVED 김*치 님이 150,000원을 보냈습니다.");
    }

    @Test
    @DisplayName("그날 자정 전까지 못 보내면 이유를 남기고 끝낸다. 자동이체는 다음 달로 넘어간다")
    void giveUpAtMidnight() {
        LocalDateTime at = TODAY.plusDays(1).atTime(21, 0);
        Long once = schedule(RepeatType.ONCE, 150_000, at);
        Long monthly = schedule(RepeatType.MONTHLY, 150_000, at);
        runAt(at);
        runAt(at.plusHours(1));
        assertThat(runs(once)).isEmpty();
        runAt(at.plusHours(2));

        assertThat(runs(once)).containsExactly("INSUFFICIENT_BALANCE");
        assertThat(scheduleStatus(once)).isEqualTo("ENDED");
        assertThat(runs(monthly)).containsExactly("INSUFFICIENT_BALANCE");
        assertThat(scheduleStatus(monthly)).isEqualTo("ACTIVE");
        assertThat(nextRunAt(monthly)).isEqualTo(at.plusMonths(1));
        assertThat(jdbc.sql("select last_failure from scheduled_transfer where id = ?").param(monthly)
                .query(String.class).optional()).isEmpty();
        assertThat(balance(from)).isEqualTo(100_000);
        String notSent = " 홍*동 님에게 150,000원을 보내지 못했습니다(%s). 잔액이 부족합니다. %s";
        String retry = "오늘 자정 전까지 매시 정각에 다시 시도합니다.";
        assertThat(notifications(from)).as("여러 번 다시 시도해도 지연과 실패를 한 번씩만 알린다").containsExactlyInAnyOrder(
                "SCHEDULE_DELAYED" + notSent.formatted("예약 송금", retry),
                "SCHEDULE_DELAYED" + notSent.formatted("자동이체", retry),
                "SCHEDULE_FAILED" + notSent.formatted("예약 송금", "다시 보내지 않습니다."),
                "SCHEDULE_FAILED" + notSent.formatted("자동이체", "다음 달에는 예정대로 보냅니다."));
        assertThat(notifications(to)).isEmpty();

        runAt(at.plusMonths(1));
        assertThat(notifications(from)).as("다음 달에 또 실패하면 새로 알린다").hasSize(5);
    }

    @Test
    @DisplayName("1일 한도를 넘어도 다시 시도한다")
    void dailyLimit() throws Exception {
        LocalDateTime at = TODAY.plusDays(1).atTime(9, 0);
        schedule(RepeatType.ONCE, 50_000, at);
        jdbc.sql("update account set daily_limit = 49999 where account_no = ?").param(from.accountNo()).update();
        runAt(at);
        getAs(from, PATH).andExpect(jsonPath("$.schedules[0].retryReason").value("1일 송금 한도를 넘었습니다."));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"보내는 계좌 정지, ACCOUNT_FROZEN", "받는 계좌 정지, ACCOUNT_FROZEN", "잠긴 회원, MEMBER_LOCKED"})
    @DisplayName("그날 풀리기 어려운 이유면 바로 실패로 끝낸다")
    void failImmediately(String cause, String code) throws Exception {
        LocalDateTime at = TODAY.plusDays(1).atTime(9, 0);
        Long id = schedule(RepeatType.ONCE, 1_000, at);
        if (cause.equals("잠긴 회원")) {
            jdbc.sql("update member set status = 'LOCKED' where id = ?").param(from.id()).update();
        } else {
            jdbc.sql("update account set status = 'FROZEN' where account_no = ?")
                    .param((cause.startsWith("보내는") ? from : to).accountNo()).update();
        }
        runAt(at);
        assertThat(runs(id)).containsExactly(code);
        assertThat(scheduleStatus(id)).isEqualTo("ENDED");
        assertThat(balance(to)).isZero();
        assertThat(notifications(from)).singleElement().asString().startsWith("SCHEDULE_FAILED")
                .contains(ErrorCode.valueOf(code).message());
    }

    @Test
    @DisplayName("여러 실행기가 동시에 같은 예약을 보내도 한 번씩만 나간다")
    void concurrentRunners() throws Exception {
        LocalDateTime at = TODAY.plusDays(1).atTime(9, 0);
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ids.add(schedule(RepeatType.MONTHLY, 1_000, at));
        }
        ScheduledTransferRunner runner = runnerAt(at);
        assertThat(runConcurrently(Collections.nCopies(8, runner::runDue))).isEmpty();
        runner.runDue(); // 줄이 길어 미룬 것이 있으면 마저 보낸다.

        assertThat(ids).allSatisfy(id -> assertThat(runs(id)).containsExactly("SENT"));
        assertThat(balance(to)).isEqualTo(10_000);
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("보내는 것과 동시에 취소하면 둘 중 하나만 된다")
    void cancelWhileSending() throws Exception {
        LocalDateTime at = TODAY.plusDays(1).atTime(9, 0);
        int sent = 0;
        for (int i = 0; i < 20; i++) {
            Long id = schedule(RepeatType.ONCE, 1_000, at);
            Map<ErrorCode, Integer> rejected = runConcurrently(
                    List.of(runnerAt(at)::runDue, () -> service.cancel(from.id(), id)));
            boolean canceled = rejected.isEmpty();
            assertThat(scheduleStatus(id)).isEqualTo(canceled ? "CANCELED" : "ENDED");
            assertThat(runs(id)).hasSize(canceled ? 0 : 1);
            sent += canceled ? 0 : 1;
        }
        assertThat(balance(to)).isEqualTo(sent * 1_000L);
    }

    @Test
    @DisplayName("취소하면 보내지 않는다. 다시 취소해도 성공이고, 남의 예약과 끝난 예약은 취소할 수 없다")
    void cancel() throws Exception {
        LocalDateTime at = TODAY.plusDays(1).atTime(9, 0);
        Long id = schedule(RepeatType.MONTHLY, 1_000, at);
        cancelAs(to, id).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SCHEDULE_NOT_FOUND"));
        cancelAs(from, id).andExpect(status().isNoContent());
        cancelAs(from, id).andExpect(status().isNoContent());
        runAt(at);
        assertThat(balance(to)).isZero();
        getAs(from, PATH).andExpect(jsonPath("$.schedules").isEmpty());

        Long ended = schedule(RepeatType.ONCE, 1_000, at);
        runAt(at);
        cancelAs(from, ended).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SCHEDULE_ENDED"));
    }

    @Test
    @DisplayName("같은 키로 동시에 등록해도 예약은 하나만 생긴다")
    void registerOnce() throws Exception {
        ScheduleTransferRequest request = request(RepeatType.ONCE, 1_000, TODAY.plusDays(1).atTime(9, 0));
        String key = newKey();
        assertThat(runConcurrently(Collections.nCopies(20, () -> service.schedule(from.id(), key, request)))).isEmpty();
        assertThat(jdbc.sql("select count(*) from scheduled_transfer where member_id = ?").param(from.id())
                .query(Long.class).single()).isEqualTo(1);
        postAs(from, key, PATH, request).andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "true"));
    }

    @Test
    @DisplayName("서로에게 동시에 예약하고 송금해도 데드락이 나지 않는다")
    void noDeadlock() throws Exception {
        chargeService.charge(to.id(), newKey(), new ChargeRequest(to.accountNo(), 100_000L));
        long before = deadlocks();
        List<Runnable> tasks = new ArrayList<>();
        LocalDateTime at = TODAY.plusDays(1).atTime(9, 0);
        for (int i = 0; i < 15; i++) {
            tasks.add(() -> schedule(RepeatType.ONCE, 1, at));
            tasks.add(() -> service.schedule(to.id(), newKey(), new ScheduleTransferRequest(
                    to.accountNo(), from.accountNo(), 1L, null, RepeatType.ONCE, at.toLocalDate(), 9)));
            tasks.add(() -> transfer(from, to, 1));
            tasks.add(() -> transfer(to, from, 1));
        }
        assertThat(runConcurrently(tasks)).isEmpty();
        assertThat(deadlocks()).isEqualTo(before);
    }

    @Test
    @DisplayName("등록할 수 없는 값은 이유와 함께 거절한다")
    void rejected() throws Exception {
        LocalDateTime at = TODAY.plusDays(1).atTime(9, 0);
        expectRejected(request(RepeatType.ONCE, 1_000, TODAY.minusDays(1).atTime(9, 0)), 400, "INVALID_REQUEST");
        expectRejected(request(RepeatType.ONCE, 1_000, TODAY.plusYears(1).plusDays(1).atTime(9, 0)), 400,
                "INVALID_REQUEST");
        expectRejected(request(RepeatType.ONCE, 2_000_001, at), 400, "INVALID_REQUEST");
        expectRejected(new ScheduleTransferRequest(from.accountNo(), from.accountNo(), 1L, null, RepeatType.ONCE,
                at.toLocalDate(), 9), 400, "SAME_ACCOUNT");
        expectRejected(new ScheduleTransferRequest(to.accountNo(), from.accountNo(), 1L, null, RepeatType.ONCE,
                at.toLocalDate(), 9), 404, "ACCOUNT_NOT_FOUND");
        expectRejected(new ScheduleTransferRequest(from.accountNo(), to.accountNo(), 1L, null, RepeatType.ONCE,
                at.toLocalDate(), 24), 400, "INVALID_REQUEST");
        for (int i = 0; i < 20; i++) {
            schedule(RepeatType.ONCE, 1, at);
        }
        expectRejected(request(RepeatType.ONCE, 1, at), 409, "SCHEDULE_LIMIT_EXCEEDED");
    }

    private void expectRejected(ScheduleTransferRequest request, int status, String code) throws Exception {
        postAs(from, PATH, request).andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private ResultActions cancelAs(User user, Long id) throws Exception {
        return mvc.perform(delete(PATH + "/" + id).header("Authorization", "Bearer " + user.token()));
    }

    private ScheduleTransferRequest request(RepeatType repeat, long amount, LocalDateTime at) {
        return new ScheduleTransferRequest(
                from.accountNo(), to.accountNo(), amount, "월세", repeat, at.toLocalDate(), at.getHour());
    }

    private Long schedule(RepeatType repeat, long amount, LocalDateTime at) {
        return service.schedule(from.id(), newKey(), request(repeat, amount, at)).response().scheduleId();
    }

    /** 등록할 수 있는 날짜와 상관없이 정한 날짜로 시험하려고 옮긴다. */
    private void moveTo(Long id, LocalDateTime at) {
        jdbc.sql("""
                update scheduled_transfer set first_run_at = :at, next_run_at = :at, next_attempt_at = :at
                where id = :id""").param("at", at).param("id", id).update();
    }

    private void runAt(LocalDateTime now) {
        runnerAt(now).runDue();
    }

    /** 예약을 보내는 때만 정한 시각으로 바꾼다. 송금 자체는 지금 시각으로 기록된다. */
    private ScheduledTransferRunner runnerAt(LocalDateTime now) {
        return new ScheduledTransferRunner(repository, runRepository, transferService, accountGate, lockRetry,
                accountRepository, notifier,
                Clock.fixed(now.atZone(KST).toInstant(), KST), false);
    }

    private List<String> notifications(User user) {
        return jdbc.sql("select concat(type, ' ', body) from notification where member_id = ? order by id")
                .param(user.id()).query(String.class).list();
    }

    private LocalDateTime nextRunAt(Long id) {
        return jdbc.sql("select next_run_at from scheduled_transfer where id = ?").param(id)
                .query(LocalDateTime.class).single();
    }

    private String scheduleStatus(Long id) {
        return jdbc.sql("select status from scheduled_transfer where id = ?").param(id).query(String.class).single();
    }

    /** 회차별 결과. 보냈으면 SENT, 아니면 실패 이유 */
    private List<String> runs(Long id) {
        return jdbc.sql("""
                select coalesce(failure, 'SENT') from scheduled_transfer_run
                where schedule_id = ? order by scheduled_at""").param(id).query(String.class).list();
    }
}
