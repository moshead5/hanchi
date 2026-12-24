package com.hanchi.simulation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.MoneyTest;
import com.hanchi.auth.LoginRequest;
import com.hanchi.member.SignUpRequest;
import com.hanchi.simulation.SimulationResponse.Account;
import com.hanchi.simulation.SimulationResponse.Result;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class SimulationTest extends MoneyTest {

    private static final String PATH = "/api/v1/admin/transfer-simulation";

    @Autowired
    private SimulationRunner runner;

    private User admin;

    @BeforeEach
    void createAdmin() {
        String email = UUID.randomUUID() + "@example.com";
        Long id = memberService.signUp(new SignUpRequest(email, PASSWORD, "박관리")).memberId();
        jdbc.sql("update member set role = 'ADMIN' where id = ?").param(id).update();
        admin = new User(id, authService.login(new LoginRequest(email, PASSWORD)).accessToken(), null);
    }

    @Test
    @DisplayName("송금 1,000건을 동시에 보내도 잔액 합계와 계좌별 잔액이 맞고, 다시 실행하면 같은 계좌를 쓴다")
    void runTwice() throws Exception {
        User bystander = user("김한치", 50_000);
        long deadlocksBefore = deadlocks();

        postAs(admin, PATH, "").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.result").isEmpty());
        // 도는 동안 또 누르면 거절한다.
        postAs(admin, PATH, "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SIMULATION_RUNNING"));
        SimulationResponse first = waitUntilFinished();
        assertMoneyMatches(first);
        getAs(admin, PATH).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.accounts", hasSize(SimulationAccounts.COUNT)))
                .andExpect(jsonPath("$.transfers", hasSize(SimulationRunner.TRANSFERS)));

        postAs(admin, PATH, "").andExpect(status().isAccepted());
        SimulationResponse second = waitUntilFinished();
        assertMoneyMatches(second);
        assertThat(second.accounts()).extracting(Account::accountNo)
                .isEqualTo(first.accounts().stream().map(Account::accountNo).toList());

        assertThat(deadlocks() - deadlocksBefore).isZero();
        assertThat(balance(bystander)).isEqualTo(50_000);
        assertThat(jdbc.sql("select count(*) from admin_audit_log where admin_id = ? and action = 'TRANSFER_SIMULATION'")
                .param(admin.id()).query(Integer.class).single()).isEqualTo(2);
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("관리자만 실행할 수 있고, 시연용 회원으로는 가입할 수 없다")
    void adminOnly() throws Exception {
        User user = user("김한치", 0);
        postAs(user, PATH, "").andExpect(status().isForbidden());
        getAs(user, PATH).andExpect(status().isForbidden());
        mvc.perform(post(PATH)).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());

        mvc.perform(post("/api/v1/members").contentType("application/json")
                        .content(jsonMapper.writeValueAsString(new SignUpRequest("simulation-1", PASSWORD, "김한치"))))
                .andExpect(status().isBadRequest());
    }

    private SimulationResponse waitUntilFinished() throws InterruptedException {
        for (int i = 0; i < 600; i++) {
            SimulationResponse response = runner.status();
            // 도는 동안 언제 읽어도 DB의 잔액 합계는 처음과 같다.
            assertTotalUnchanged(response.accounts());
            if (response.status() != SimulationStatus.RUNNING) {
                return response;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("60초 안에 끝나지 않았다");
    }

    private static void assertMoneyMatches(SimulationResponse response) {
        assertThat(response.status()).isEqualTo(SimulationStatus.COMPLETED);
        assertThat(response.succeeded()).isEqualTo(SimulationRunner.TRANSFERS);
        assertThat(response.rejected()).isZero();
        Result result = response.result();
        assertThat(result.recorded()).isEqualTo(SimulationRunner.TRANSFERS);
        assertThat(result.wrongAccounts()).isZero();
    }

    private static void assertTotalUnchanged(List<Account> accounts) {
        assertThat(accounts.stream().mapToLong(Account::balance).sum())
                .isEqualTo(accounts.stream().mapToLong(Account::startBalance).sum());
    }
}
