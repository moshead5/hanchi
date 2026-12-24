package com.hanchi.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.MoneyTest;
import com.hanchi.auth.LoginRequest;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.member.SignUpRequest;
import com.jayway.jsonpath.JsonPath;
import java.nio.file.Files;
import java.nio.file.Path;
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

class ReversalTest extends MoneyTest {

    @Autowired
    ReversalService reversalService;

    private User admin;

    @BeforeEach
    void createAdmin() {
        String email = UUID.randomUUID() + "@example.com";
        Long id = memberService.signUp(new SignUpRequest(email, PASSWORD, "박관리")).memberId();
        jdbc.sql("update member set role = 'ADMIN' where id = ?").param(id).update();
        admin = new User(id, authService.login(new LoginRequest(email, PASSWORD)).accessToken(), null);
    }

    @Test
    @DisplayName("원래 거래는 그대로 두고 반대 거래를 추가해 돈을 되돌린다")
    void reverse() throws Exception {
        User from = user("김한치", 100_000);
        User to = user("홍길동", 5_000);
        String txNo = send(from, to, 30_000);
        List<String> before = entries(txNo);

        String body = cancel(admin, txNo)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("REVERSAL"))
                .andExpect(jsonPath("$.originalTxNo").value(txNo))
                .andExpect(jsonPath("$.amount").value(30_000))
                .andExpect(jsonPath("$.fee").value(0))
                .andReturn().getResponse().getContentAsString();

        assertThat(entries(txNo)).isEqualTo(before);
        assertThat(entries(JsonPath.read(body, "$.txNo"))).containsExactly(
                "USER DEBIT 30000 5000", "USER CREDIT 30000 100000");
        assertLedgerConsistent();

        getAs(from, "/api/v1/accounts/" + from.accountNo() + "/entries")
                .andExpect(jsonPath("$.entries[0].txType").value("REVERSAL"))
                .andExpect(jsonPath("$.entries[0].side").value("CREDIT"))
                .andExpect(jsonPath("$.entries[0].counterpartyName").value("홍*동"))
                .andExpect(jsonPath("$.entries[0].memo").value("점심값"))
                .andExpect(jsonPath("$.entries[0].reversed").value(false))
                .andExpect(jsonPath("$.entries[1].txNo").value(txNo))
                .andExpect(jsonPath("$.entries[1].reversed").value(true));
        getAs(to, "/api/v1/accounts/" + to.accountNo() + "/entries")
                .andExpect(jsonPath("$.entries[0].txType").value("REVERSAL"))
                .andExpect(jsonPath("$.entries[0].side").value("DEBIT"))
                .andExpect(jsonPath("$.entries[0].counterpartyName").value("김*치"))
                .andExpect(jsonPath("$.entries[1].reversed").value(true));
        getAs(from, "/api/v1/transactions/" + txNo).andExpect(jsonPath("$.reversed").value(true));
    }

    @Test
    @DisplayName("누가 왜 취소했는지 관리 기록에 거래번호와 함께 남긴다")
    void auditLog() throws Exception {
        User from = user("김한치", 10_000);
        User to = user("홍길동", 0);
        String txNo = send(from, to, 1_000);
        cancel(admin, txNo).andExpect(status().isCreated());
        cancel(admin, txNo).andExpect(status().isConflict());

        // 보낸 회원과 받은 회원 어느 쪽에서 찾아도 나온다.
        for (User member : List.of(from, to)) {
            getAs(admin, "/api/v1/admin/audit-logs?memberId=" + member.id())
                    .andExpect(jsonPath("$.logs", hasSize(1)))
                    .andExpect(jsonPath("$.logs[0].action").value("TRANSFER_REVERSAL"))
                    .andExpect(jsonPath("$.logs[0].adminName").value("박관리"))
                    .andExpect(jsonPath("$.logs[0].accountNo").value(to.accountNo()))
                    .andExpect(jsonPath("$.logs[0].txNo").value(txNo))
                    .andExpect(jsonPath("$.logs[0].reason").value("잘못 보냄"));
        }
    }

    @Test
    @DisplayName("수수료가 있던 때의 송금은 수수료까지 돌려준다")
    void reverseOldTransferWithFee() throws Exception {
        User from = user("김한치", 100_000);
        User to = user("홍길동", 0);
        String txNo = send(from, to, 50_000);
        addOldFee(txNo, from);

        String reversal = JsonPath.read(cancel(admin, txNo)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fee").value(500))
                .andReturn().getResponse().getContentAsString(), "$.txNo");

        assertThat(entries(reversal)).containsExactly(
                "USER DEBIT 50000 0", "USER CREDIT 50500 100000", "SYSTEM_FEE DEBIT 500 null");
        assertLedgerConsistent();
        // 돌려받은 수수료는 낸 사람에게만 보인다.
        getAs(from, "/api/v1/accounts/" + from.accountNo() + "/entries")
                .andExpect(jsonPath("$.entries[0].amount").value(50_500))
                .andExpect(jsonPath("$.entries[0].fee").value(500));
        getAs(to, "/api/v1/accounts/" + to.accountNo() + "/entries").andExpect(jsonPath("$.entries[0].fee").value(0));
        getAs(from, "/api/v1/transactions/" + reversal).andExpect(jsonPath("$.fee").value(500));
        getAs(to, "/api/v1/transactions/" + reversal).andExpect(jsonPath("$.fee").value(0));
    }

    @Test
    @DisplayName("백업 복구를 확인하는 SQL은 취소 거래와 예전 수수료가 있어도 문제를 0으로 센다")
    void verifySql() throws Exception {
        User from = user("김한치", 200_000);
        User to = user("홍길동", 0);
        cancel(admin, send(from, to, 1_000)).andExpect(status().isCreated());
        String oldTxNo = send(from, to, 50_000);
        addOldFee(oldTxNo, from);
        String sql = Files.readString(Path.of("loadtest/verify.sql")).split(";")[0];

        assertThat(problems(sql)).containsExactly(0L, 0L, 0L, 0L);
        cancel(admin, oldTxNo).andExpect(status().isCreated());
        assertThat(problems(sql)).containsExactly(0L, 0L, 0L, 0L);
    }

    private List<Long> problems(String sql) {
        return jdbc.sql(sql).query((row, index) -> row.getLong("문제")).list();
    }

    @Test
    @DisplayName("취소할 수 없는 거래는 이유를 알려주고 아무것도 남기지 않는다")
    void rejected() throws Exception {
        User from = user("김한치", 10_000);
        User to = user("홍길동", 0);
        User other = user("박문어", 0);
        String txNo = send(from, to, 5_000);

        cancel(from, txNo).andExpect(status().isForbidden());
        postAs(admin, path(txNo), Map.of("reason", " ")).andExpect(status().isBadRequest());
        for (String unknown : List.of("01KD5B3V7Q8M2N4P6R9S1T5W0X", "없는거래")) {
            expectCode(cancel(admin, unknown), 404, "TRANSACTION_NOT_FOUND");
            expectCode(getAs(from, "/api/v1/transactions/" + unknown), 404, "TRANSACTION_NOT_FOUND");
        }
        String charge = jdbc.sql("""
                select t.tx_no from ledger_transaction t join account a on a.id = t.to_account_id
                where a.account_no = ? and t.type = 'CHARGE'""").param(from.accountNo()).query(String.class).single();
        expectCode(cancel(admin, charge), 409, "NOT_REVERSIBLE");

        // 받은 사람이 이미 썼으면 되돌릴 돈이 없다. 다시 채우면 취소할 수 있다.
        send(to, other, 1);
        expectCode(cancel(admin, txNo), 409, "INSUFFICIENT_BALANCE");
        assertThat(balance(to)).isEqualTo(4_999);
        send(other, to, 1);
        String reversal = JsonPath.read(cancel(admin, txNo).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.txNo");
        expectCode(cancel(admin, txNo), 409, "ALREADY_REVERSED");
        expectCode(cancel(admin, reversal), 409, "NOT_REVERSIBLE");

        assertThat(balance(from)).isEqualTo(10_000);
        assertThat(balance(to)).isZero();
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("계좌가 정지되거나 회원이 잠겨도 취소할 수 있다")
    void reverseFrozen() throws Exception {
        User from = user("김한치", 10_000);
        User to = user("홍길동", 0);
        String txNo = send(from, to, 5_000);
        jdbc.sql("update account set status = 'FROZEN' where account_no in (?, ?)")
                .param(from.accountNo()).param(to.accountNo()).update();
        jdbc.sql("update member set status = 'LOCKED' where id = ?").param(to.id()).update();
        cancel(admin, txNo).andExpect(status().isCreated());
        assertThat(balance(from)).isEqualTo(10_000);
    }

    @Test
    @DisplayName("취소해도 그날 쓴 송금 한도는 돌아오지 않는다")
    void limitStaysUsed() throws Exception {
        User from = user("김한치", 10_000);
        User to = user("홍길동", 0);
        jdbc.sql("update account set daily_limit = 5000 where account_no = ?").param(from.accountNo()).update();
        cancel(admin, send(from, to, 5_000)).andExpect(status().isCreated());
        getAs(from, "/api/v1/accounts/" + from.accountNo()).andExpect(jsonPath("$.remainingLimit").value(0));
    }

    @Test
    @DisplayName("관리자는 어느 회원의 거래든 볼 수 있고, 회원은 그 주소를 쓸 수 없다")
    void adminEntries() throws Exception {
        User from = user("김한치", 10_000);
        String txNo = send(from, user("홍길동", 0), 1_000);
        String path = "/api/v1/admin/accounts/" + from.accountNo() + "/entries";
        getAs(admin, path + "?size=1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries[0].txNo").value(txNo))
                .andExpect(jsonPath("$.hasNext").value(true));
        getAs(from, path).andExpect(status().isForbidden());
        // 시스템 계좌는 보여주지 않는다.
        expectCode(getAs(admin, "/api/v1/admin/accounts/000000000001/entries"), 404, "ACCOUNT_NOT_FOUND");
    }

    @Test
    @DisplayName("같은 송금을 동시에 50번 취소해도 한 번만 되돌린다")
    void concurrentReversals() throws Exception {
        User from = user("김한치", 10_000);
        User to = user("홍길동", 100_000);
        String txNo = send(from, to, 1_000);
        long deadlocksBefore = deadlocks();

        assertThat(runConcurrently(Collections.nCopies(50, () -> reverse(txNo))))
                .isEqualTo(Map.of(ErrorCode.ALREADY_REVERSED, 49));

        assertThat(deadlocks()).isEqualTo(deadlocksBefore);
        assertThat(balance(from)).isEqualTo(10_000);
        assertThat(balance(to)).isEqualTo(100_000);
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("두 사람이 서로 보내는 중에 취소해도 데드락이 없고 1원도 틀리지 않는다")
    void reverseDuringTransfers() throws Exception {
        User a = user("김한치", 1_000_000);
        User b = user("홍길동", 1_000_000);
        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            String txNo = i % 2 == 0 ? send(a, b, 1_000) : send(b, a, 1_000);
            tasks.add(() -> reverse(txNo));
            tasks.add(() -> transfer(a, b, 10));
            tasks.add(() -> transfer(b, a, 10));
        }
        long deadlocksBefore = deadlocks();

        assertThat(runConcurrently(tasks)).isEmpty();

        assertThat(deadlocks()).isEqualTo(deadlocksBefore);
        assertThat(balance(a)).isEqualTo(1_000_000);
        assertThat(balance(b)).isEqualTo(1_000_000);
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("받은 사람이 돈을 쓰는 것과 동시에 취소하면 둘 중 하나만 된다")
    void reverseWhileSpending() throws Exception {
        for (int round = 0; round < 20; round++) {
            User from = user("김한치", 1_000);
            User to = user("홍길동", 0);
            User shop = user("박문어", 0);
            String txNo = send(from, to, 1_000);

            assertThat(runConcurrently(List.of(() -> reverse(txNo), () -> transfer(to, shop, 1_000))))
                    .isEqualTo(Map.of(ErrorCode.INSUFFICIENT_BALANCE, 1));
            assertThat(balance(to)).isZero();
            assertThat(balance(from) + balance(shop)).isEqualTo(1_000);
        }
        assertLedgerConsistent();
    }

    private void reverse(String txNo) {
        reversalService.reverse(admin.id(), txNo, new ReverseTransferRequest("잘못 보냄"));
    }

    private String send(User from, User to, long amount) {
        return transferService.transfer(from.id(), newKey(),
                new TransferRequest(from.accountNo(), to.accountNo(), amount, "점심값")).response().txNo();
    }

    private static String path(String txNo) {
        return "/api/v1/admin/transactions/" + txNo + "/reversal";
    }

    private ResultActions cancel(User actor, String txNo) throws Exception {
        return postAs(actor, path(txNo), new ReverseTransferRequest("잘못 보냄"));
    }

    private static void expectCode(ResultActions actions, int status, String code) throws Exception {
        actions.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private List<String> entries(String txNo) {
        return jdbc.sql("""
                select concat(a.type, ' ', e.side, ' ', e.amount, ' ', coalesce(e.balance_after, 'null'))
                from ledger_entry e join account a on a.id = e.account_id
                join ledger_transaction t on t.id = e.transaction_id
                where t.tx_no = ? order by e.id""").param(txNo).query(String.class).list();
    }
}
