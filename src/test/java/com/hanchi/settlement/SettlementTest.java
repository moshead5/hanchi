package com.hanchi.settlement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.MoneyTest;
import com.hanchi.auth.LoginRequest;
import com.hanchi.member.SignUpRequest;
import com.hanchi.payment.ApprovePaymentRequest;
import com.hanchi.payment.CardService;
import com.hanchi.payment.CreateMerchantRequest;
import com.hanchi.payment.MerchantPrincipal;
import com.hanchi.payment.MerchantService;
import com.hanchi.payment.PaymentService;
import com.hanchi.payment.PayoutService;
import com.hanchi.payment.RefundPaymentRequest;
import com.hanchi.transfer.ReversalService;
import com.hanchi.transfer.ReverseTransferRequest;
import com.hanchi.transfer.TransferRequest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

class SettlementTest extends MoneyTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));
    /** 자정부터 00:30 사이에 실행해도 정산할 수 있는 마지막 날 */
    private static final LocalDate DAY3 =
            LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusMinutes(30).toLocalDate().minusDays(1);
    private static final LocalDate DAY2 = DAY3.minusDays(1);
    private static final LocalDate DAY1 = DAY3.minusDays(2);

    @Autowired
    SettlementRunner runner;

    @Autowired
    ReversalService reversalService;

    @Autowired
    TransactionTemplate transaction;

    @Autowired
    CardService cardService;

    @Autowired
    MerchantService merchantService;

    @Autowired
    PaymentService paymentService;

    @Autowired
    PayoutService payoutService;

    /** 정산은 DB 전체를 다루므로 다른 테스트가 남긴 데이터를 지우고 시작한다. */
    @BeforeEach
    void clear() {
        for (String table : List.of("reconciliation_diff", "account_daily_balance", "daily_settlement",
                "BATCH_STEP_EXECUTION_CONTEXT", "BATCH_STEP_EXECUTION", "BATCH_JOB_EXECUTION_CONTEXT",
                "BATCH_JOB_EXECUTION_PARAMS", "BATCH_JOB_EXECUTION", "BATCH_JOB_INSTANCE", "admin_audit_log",
                "idempotency_key", "ledger_entry", "scheduled_transfer_run", "scheduled_transfer",
                "merchant_payout", "payment_refund", "payment", "merchant", "payment_card",
                // 취소 거래가 원래 거래를 가리키므로 나중 것부터 지운다.
                "ledger_transaction order by id desc", "account where type in ('USER', 'SYSTEM_SALES')")) {
            jdbc.sql("delete from " + table).update();
        }
    }

    @Test
    @DisplayName("밀린 날을 차례로 정산하고, 거래가 없는 날도 잔액이 이어진다")
    void settlePendingDays() {
        User a = user("김한치", 100_000);
        User b = user("박문어", 0);
        String oldTxNo = transferService.transfer(a.id(), newKey(),
                new TransferRequest(a.accountNo(), b.accountNo(), 30_000L, null)).response().txNo();
        addOldFee(oldTxNo, a);
        moveTodayTo(DAY1);
        transfer(b, a, 10_000);
        moveTodayTo(DAY3);
        transfer(a, b, 1); // 오늘 거래는 정산하지 않는다.

        runner.settlePending();

        assertThat(statuses()).containsExactly(DAY1 + " COMPLETED", DAY2 + " COMPLETED", DAY3 + " COMPLETED");
        assertThat(closings(DAY1)).containsExactly(
                "SYSTEM_CASH 0 100000 0 100000", "SYSTEM_FEE 0 0 500 500", "USER 0 30500 100000 69500", "USER 0 0 30000 30000");
        assertThat(closings(DAY2)).containsExactly(
                "SYSTEM_CASH 100000 0 0 100000", "SYSTEM_FEE 500 0 0 500", "USER 69500 0 0 69500", "USER 30000 0 0 30000");
        assertThat(closings(DAY3)).containsExactly(
                "SYSTEM_CASH 100000 0 0 100000", "SYSTEM_FEE 500 0 0 500", "USER 69500 0 10000 79500", "USER 30000 10000 0 20000");
        assertThat(jdbc.sql("""
                select concat_ws(' ', charge_amount, transfer_count, transfer_amount, fee_amount, debit_total, credit_total)
                from daily_settlement where business_date = ?""").param(DAY1).query(String.class).single())
                .isEqualTo("100000 1 30000 500 130500 130500");

        runner.settlePending();
        assertThat(jdbc.sql("select count(*) from BATCH_JOB_EXECUTION").query(Long.class).single())
                .as("끝난 날은 다시 실행하지 않는다").isEqualTo(3);
    }

    @Test
    @DisplayName("다음 날 취소해도 보낸 날의 정산은 그대로고, 취소한 날에 반대로 기록되어 돈이 맞는다")
    void settleReversal() {
        User a = user("김한치", 100_000);
        User b = user("박문어", 0);
        String txNo = transferService.transfer(a.id(), newKey(),
                new TransferRequest(a.accountNo(), b.accountNo(), 30_000L, null)).response().txNo();
        addOldFee(txNo, a);
        moveTodayTo(DAY2);
        reversalService.reverse(admin().id(), txNo, new ReverseTransferRequest("테스트 사유"));
        moveTodayTo(DAY3);

        runner.settlePending();

        assertThat(diffs()).isEmpty();
        assertThat(statuses()).containsExactly(DAY2 + " COMPLETED", DAY3 + " COMPLETED");
        assertThat(closings(DAY2)).containsExactly(
                "SYSTEM_CASH 0 100000 0 100000", "SYSTEM_FEE 0 0 500 500", "USER 0 30500 100000 69500", "USER 0 0 30000 30000");
        assertThat(closings(DAY3)).containsExactly(
                "SYSTEM_CASH 100000 0 0 100000", "SYSTEM_FEE 500 500 0 0", "USER 69500 0 30500 100000", "USER 30000 30000 0 0");
        assertThat(jdbc.sql("""
                select concat_ws(' ', transfer_count, transfer_amount, reversal_amount, fee_amount, debit_total, credit_total)
                from daily_settlement where business_date = ?""").param(DAY3).query(String.class).single())
                .isEqualTo("0 0 30000 -500 30500 30500");
    }

    @Test
    @DisplayName("결제와 환불을 보관 계좌까지 마감하고, 결제한 날과 환불한 날에 따로 센다")
    void settlePayments() throws Exception {
        User a = user("김한치", 100_000);
        User admin = admin();
        String key = merchantService.create(admin.id(), new CreateMerchantRequest("제자리", a.accountNo())).apiKey();
        MerchantPrincipal merchant = merchantService.authenticate(key).orElseThrow();
        String card = cardService.issue(a.id(), a.accountNo()).cardNo();
        String txNo = paymentService.approve(merchant, new ApprovePaymentRequest("1", 30_000L, card)).pgTxId();
        moveTodayTo(DAY2);
        paymentService.refund(merchant, new RefundPaymentRequest("1", txNo, 10_000L, "cancel:1"));
        moveTodayTo(DAY3);

        runner.settlePending();

        assertThat(diffs()).isEmpty();
        assertThat(statuses()).containsExactly(DAY2 + " COMPLETED", DAY3 + " COMPLETED");
        assertThat(payouts()).as("지급은 정산이 끝난 뒤 한 번").containsExactly(DAY3 + " 20000");
        assertThat(balance(a)).isEqualTo(100_000);
        assertLedgerConsistent();
        assertThat(jdbc.sql("""
                select concat_ws(' ', charge_amount, transfer_count, payment_amount, refund_amount, debit_total)
                from daily_settlement order by business_date""").query(String.class).list())
                .containsExactly("100000 0 30000 0 130000", "0 0 0 10000 10000");
        getAs(admin, "/api/v1/admin/settlements/" + DAY3)
                .andExpect(jsonPath("$.settlement.refundAmount").value(10_000))
                .andExpect(jsonPath("$.memberBalance").value(80_000))
                .andExpect(jsonPath("$.salesBalance").value(20_000));
    }

    @Test
    @DisplayName("대금은 정산이 끝난 날까지 한 번만 지급하고, 지급한 뒤의 환불은 다음 대금에서 뺀다")
    void payout() throws Exception {
        User buyer = user("김한치", 100_000);
        User owner = user("박사장", 0);
        MerchantPrincipal merchant = merchantService.authenticate(merchantService.create(
                admin().id(), new CreateMerchantRequest("제자리", owner.accountNo())).apiKey()).orElseThrow();
        String card = cardService.issue(buyer.id(), buyer.accountNo()).cardNo();
        String txNo = paymentService.approve(merchant, new ApprovePaymentRequest("1", 30_000L, card)).pgTxId();
        moveTodayTo(DAY1);
        paymentService.approve(merchant, new ApprovePaymentRequest("today", 1_000L, card));

        payoutService.payAll(DAY1);
        assertThat(payouts()).as("정산하기 전에는 지급하지 않는다").isEmpty();
        jdbc.sql("update account set status = 'FROZEN' where account_no = ?").param(owner.accountNo()).update();
        runner.settlePending();
        assertThat(payouts()).as("정지된 계좌에는 풀릴 때까지 지급하지 않는다").isEmpty();
        jdbc.sql("update account set status = 'ACTIVE' where account_no = ?").param(owner.accountNo()).update();
        runConcurrently(Collections.nCopies(10, () -> payoutService.payAll(DAY3)));
        assertThat(payouts()).containsExactly(DAY3 + " 30000");
        assertThat(balance(owner)).isEqualTo(30_000);

        // 다음 날: 어제 지급한 돈보다 환불이 많으면 지급하지 않고, 결제가 더 들어오면 빼고 지급한다.
        jdbc.sql("delete from merchant_payout").update();
        jdbc.sql("""
                insert into merchant_payout (merchant_id, business_date, transaction_id, amount, created_at)
                select ?, ?, id, amount, created_at from ledger_transaction where type = 'PAYOUT'""")
                .params(merchant.id(), DAY1).update();
        jdbc.sql("update ledger_transaction set business_date = ? where type = 'PAYOUT'").param(DAY2).update();
        jdbc.sql("""
                update ledger_entry e join ledger_transaction t on t.id = e.transaction_id
                set e.business_date = t.business_date where t.type = 'PAYOUT'""").update();
        paymentService.refund(merchant, new RefundPaymentRequest("1", txNo, 5_000L, "cancel:1"));
        moveTodayTo(DAY3);
        resettle();
        assertThat(diffs()).isEmpty();
        assertThat(payouts()).as("1,000 - 5,000원이라 지급하지 않는다").containsExactly(DAY1 + " 30000");

        paymentService.approve(merchant, new ApprovePaymentRequest("2", 10_000L, card));
        moveTodayTo(DAY3);
        resettle();
        runner.settlePending();
        assertThat(payouts()).containsExactly(DAY1 + " 30000", DAY3 + " 6000");
        assertThat(balance(owner)).isEqualTo(36_000);
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("DB에서 잔액을 1원 고치면 그 계좌를 정확히 찾고, 되돌려 다시 검증할 때까지 다음 날로 넘어가지 않는다")
    void detectChangedBalance() throws Exception {
        User a = user("김한치", 10_000);
        user("박문어", 10_000);
        moveTodayTo(DAY2);
        jdbc.sql("update account set balance = balance - 1 where account_no = ?").param(a.accountNo()).update();

        runner.settlePending();
        runner.settlePending();

        assertThat(statuses()).containsExactly(DAY2 + " MISMATCH");
        assertThat(diffs()).containsExactly("V3 " + a.accountNo() + " - 10000 9999");

        User admin = admin();
        jdbc.sql("update account set balance = balance + 1 where account_no = ?").param(a.accountNo()).update();
        run(admin, DAY3).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PREVIOUS_DAY_NOT_SETTLED"));
        run(admin, DAY2).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("RUNNING"));
        await(DAY3, SettlementStatus.COMPLETED);
        assertThat(statuses()).containsExactly(DAY2 + " COMPLETED", DAY3 + " COMPLETED");
        assertThat(diffs()).isEmpty();
    }

    @Test
    @DisplayName("빠진 분개와 틀린 거래 후 잔액을 찾고, 조치한 불일치는 다시 올리지 않는다")
    void detectBrokenLedger() throws Exception {
        User a = user("김한치", 10_000);
        User b = user("박문어", 10_000);
        String txNo = transferService.transfer(a.id(), newKey(),
                new TransferRequest(a.accountNo(), b.accountNo(), 1_000L, null)).response().txNo();
        moveTodayTo(DAY3);
        jdbc.sql("""
                delete e from ledger_entry e join ledger_transaction t on t.id = e.transaction_id
                where t.tx_no = ? and e.side = 'CREDIT'""").param(txNo).update();
        jdbc.sql("""
                update ledger_entry e join ledger_transaction t on t.id = e.transaction_id
                set e.balance_after = 8000 where t.tx_no = ? and e.side = 'DEBIT'""").param(txNo).update();

        runner.settlePending();
        assertThat(diffs()).containsExactly(
                "V1 - " + txNo + " 1000 0",
                "V2 " + a.accountNo() + " - 9000 8000",
                "V3 " + a.accountNo() + " - 8000 9000", "V3 " + b.accountNo() + " - 10000 11000",
                "V4 - - 19000 20000");

        User admin = admin();
        getAs(admin, "/api/v1/admin/settlements/" + DAY3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.settlement.status").value("MISMATCH"))
                .andExpect(jsonPath("$.settlement.diffCount").value(5))
                .andExpect(jsonPath("$.accountCount").value(2))
                .andExpect(jsonPath("$.cashBalance").value(20_000))
                .andExpect(jsonPath("$.memberBalance").value(19_000))
                .andExpect(jsonPath("$.diffs[0].checkType").value("V1"))
                .andExpect(jsonPath("$.diffs[0].txNo").value(txNo))
                .andExpect(jsonPath("$.diffs[0].accountNo").value(nullValue()));
        List<Long> ids = jdbc.sql("select id from reconciliation_diff order by id").query(Long.class).list();
        for (Long id : ids) {
            resolve(admin, id).andExpect(status().isOk()).andExpect(jsonPath("$.resolvedAt").isNotEmpty());
        }
        resolve(admin, ids.getFirst()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DIFF_ALREADY_RESOLVED"));
        resolve(admin, Long.MAX_VALUE).andExpect(status().isNotFound());

        run(admin, DAY3).andExpect(status().isAccepted());
        await(DAY3, SettlementStatus.COMPLETED);
        assertThat(diffs()).hasSize(5);
        getAs(admin, "/api/v1/admin/audit-logs")
                .andExpect(jsonPath("$.logs", hasSize(6)))
                .andExpect(jsonPath("$.logs[0].action").value("SETTLEMENT_RUN"))
                .andExpect(jsonPath("$.logs[0].memberId").value(nullValue()))
                .andExpect(jsonPath("$.logs[1].action").value("DIFF_RESOLVE"));
    }

    @Test
    @DisplayName("계좌별 마감 도중에 죽어도 커밋한 1,000개 다음부터 이어서 끝낸다")
    void resumeAfterCrash() {
        User owner = user("김한치", 5_000);
        jdbc.sql("""
                insert into account (member_id, account_no, type, status, balance, daily_limit, created_at)
                with recursive n as (select 1 i union all select i + 1 from n where i < 500)
                select ?, 900000000000 + n.i + 500 * (m.i - 1), 'USER', 'ACTIVE', 0, 0, now(6)
                from n join n m on m.i <= 5""").param(owner.id()).update();
        moveTodayTo(DAY3);
        long total = jdbc.sql("select count(*) from account").query(Long.class).single();
        Long blocked = jdbc.sql("select id from account order by id limit 1 offset 2200").query(Long.class).single();

        // 세 번째 묶음의 계좌를 잠가 두면 락 대기 시간을 넘겨 도중에 실패한다.
        transaction.executeWithoutResult(status -> {
            jdbc.sql("select id from account where id = ? for update").param(blocked).query(Long.class).single();
            Thread settlement = Thread.ofPlatform().start(runner::settlePending);
            join(settlement);
        });
        assertThat(statuses()).containsExactly(DAY3 + " FAILED");
        assertThat(closings(DAY3)).hasSize(2_000);

        // 프로세스가 강제 종료되면 실패로 바꿀 틈도 없이 모두 실행 중으로 남는다.
        jdbc.sql("update daily_settlement set status = 'RUNNING', finished_at = null").update();
        jdbc.sql("update BATCH_JOB_EXECUTION set status = 'STARTED', exit_code = 'UNKNOWN', end_time = null").update();
        jdbc.sql("update BATCH_STEP_EXECUTION set status = 'STARTED', exit_code = 'EXECUTING', end_time = null").update();

        runner.settlePending();

        assertThat(statuses()).containsExactly(DAY3 + " COMPLETED");
        assertThat(closings(DAY3)).hasSize((int) total);
        assertThat(jdbc.sql("""
                select write_count from BATCH_STEP_EXECUTION where step_name = 'closeAccounts'
                order by step_execution_id""").query(Long.class).list())
                .as("다시 켠 뒤에는 남은 계좌만 처리한다").containsExactly(2_000L, total - 2_000);
        assertThat(diffs()).isEmpty();
    }

    @Test
    @DisplayName("송금이 몰리는 중에 정산해도 멀쩡한 계좌를 불일치로 보지 않는다")
    void settleDuringTransfers() throws Exception {
        List<User> users = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            users.add(user("김한치", 1_000_000));
        }
        moveTodayTo(DAY1);
        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            User from = users.get(i % 5);
            User to = users.get((i + 1 + i / 5 % 4) % 5);
            tasks.add(() -> transfer(from, to, 100));
            if (i == 50) {
                tasks.add(runner::settlePending);
            }
        }
        assertThat(runConcurrently(tasks)).isEmpty();
        assertThat(diffs()).isEmpty();
        assertThat(statuses()).containsExactly(DAY1 + " COMPLETED", DAY2 + " COMPLETED", DAY3 + " COMPLETED");
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("정산 API는 관리자만 쓰고, 할 수 없는 날짜와 기간은 이유를 알려준다")
    void api() throws Exception {
        User user = user("김한치", 1_000);
        moveTodayTo(DAY2);
        getAs(user, "/api/v1/admin/settlements?from=" + DAY1 + "&to=" + DAY3).andExpect(status().isForbidden());
        run(user, DAY3).andExpect(status().isForbidden());

        User admin = admin();
        for (LocalDate date : List.of(TODAY, DAY1)) {
            run(admin, date).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_SETTLEMENT_DATE"));
        }
        getAs(admin, "/api/v1/admin/settlements/" + DAY2).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SETTLEMENT_NOT_FOUND"));
        runner.settlePending();
        run(admin, DAY2).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SETTLEMENT_COMPLETED"));

        getAs(admin, "/api/v1/admin/settlements?from=" + DAY1 + "&to=" + DAY3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.settlements[*].businessDate", contains(DAY3.toString(), DAY2.toString())))
                .andExpect(jsonPath("$.settlements[1].chargeAmount").value(1_000))
                .andExpect(jsonPath("$.settlements[1].diffCount").value(0))
                .andExpect(jsonPath("$.settlements[1].finishedAt").isNotEmpty());
        getAs(admin, "/api/v1/admin/settlements?from=" + TODAY.minusDays(91) + "&to=" + TODAY)
                .andExpect(status().isOk());
        for (String range : List.of("from=" + TODAY.minusDays(92) + "&to=" + TODAY,
                "from=" + TODAY + "&to=" + DAY1, "from=abc&to=" + TODAY, "from=" + TODAY)) {
            getAs(admin, "/api/v1/admin/settlements?" + range).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    /** 오늘 만든 계좌와 거래를 지난 날짜에 한 것으로 바꾼다. */
    private void moveTodayTo(LocalDate date) {
        jdbc.sql("update ledger_entry set business_date = :d, created_at = timestamp(:d, time(created_at)) where business_date = :t")
                .param("d", date).param("t", TODAY).update();
        jdbc.sql("update ledger_transaction set business_date = :d, created_at = timestamp(:d, time(created_at)) where business_date = :t")
                .param("d", date).param("t", TODAY).update();
        jdbc.sql("update account set created_at = :d where type = 'USER' and created_at > :d").param("d", date).update();
    }

    private User admin() {
        String email = UUID.randomUUID() + "@example.com";
        Long id = memberService.signUp(new SignUpRequest(email, PASSWORD, "박관리")).memberId();
        jdbc.sql("update member set role = 'ADMIN' where id = ?").param(id).update();
        return new User(id, authService.login(new LoginRequest(email, PASSWORD)).accessToken(), null);
    }

    private ResultActions run(User user, LocalDate date) throws Exception {
        return postAs(user, "/api/v1/admin/settlements/" + date + "/run", "");
    }

    private ResultActions resolve(User admin, Long id) throws Exception {
        return patchAs(admin, "/api/v1/admin/diffs/" + id, Map.of("resolution", "원인 확인"));
    }

    private void await(LocalDate date, SettlementStatus expected) throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            if (statuses().contains(date + " " + expected)) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError(statuses());
    }

    private static void join(Thread thread) {
        try {
            thread.join();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 정산 결과를 지우고 처음부터 다시 정산한다. */
    private void resettle() {
        for (String table : List.of("reconciliation_diff", "account_daily_balance", "daily_settlement",
                "BATCH_STEP_EXECUTION_CONTEXT", "BATCH_STEP_EXECUTION", "BATCH_JOB_EXECUTION_CONTEXT",
                "BATCH_JOB_EXECUTION_PARAMS", "BATCH_JOB_EXECUTION", "BATCH_JOB_INSTANCE")) {
            jdbc.sql("delete from " + table).update();
        }
        runner.settlePending();
    }

    private List<String> payouts() {
        return jdbc.sql("select concat(business_date, ' ', amount) from merchant_payout order by business_date")
                .query(String.class).list();
    }

    private List<String> statuses() {
        return jdbc.sql("select concat(business_date, ' ', status) from daily_settlement order by business_date")
                .query(String.class).list();
    }

    private List<String> closings(LocalDate date) {
        return jdbc.sql("""
                select concat_ws(' ', a.type, b.opening, b.debit_total, b.credit_total, b.closing)
                from account_daily_balance b join account a on a.id = b.account_id
                where b.business_date = ? order by a.id""").param(date).query(String.class).list();
    }

    private List<String> diffs() {
        return jdbc.sql("""
                select concat_ws(' ', d.check_type, coalesce(a.account_no, '-'), coalesce(t.tx_no, '-'), d.expected, d.actual)
                from reconciliation_diff d left join account a on a.id = d.account_id
                left join ledger_transaction t on t.id = d.transaction_id
                order by d.check_type, d.account_id""").query(String.class).list();
    }
}
