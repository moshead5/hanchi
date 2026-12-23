package com.hanchi.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.MoneyTest;
import com.hanchi.auth.LoginRequest;
import com.hanchi.auth.TokenResponse;
import com.hanchi.member.SignUpRequest;
import com.hanchi.transfer.ChargeRequest;
import com.hanchi.transfer.TransferRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class AdminApiTest extends MoneyTest {

    private User admin;

    @BeforeEach
    void createAdmin() {
        String email = UUID.randomUUID() + "@example.com";
        Long id = memberService.signUp(new SignUpRequest(email, PASSWORD, "박관리")).memberId();
        jdbc.sql("update member set role = 'ADMIN' where id = ?").param(id).update();
        admin = new User(id, authService.login(new LoginRequest(email, PASSWORD)).accessToken(), null);
    }

    @Test
    @DisplayName("회원 관리는 관리자만 할 수 있다")
    void adminOnly() throws Exception {
        User user = user("김한치", 0);
        getAs(user, "/api/v1/admin/members").andExpect(status().isForbidden());
        getAs(user, "/api/v1/admin/audit-logs").andExpect(status().isForbidden());
        changeMember(user, user.id(), "LOCKED").andExpect(status().isForbidden());
        changeAccount(user, user.accountNo(), "FROZEN").andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/members")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("이름과 이메일의 일부로 찾고, 계좌 수와 잔액 합계를 준다")
    void search() throws Exception {
        String name = "한치" + UUID.randomUUID().toString().substring(0, 8);
        User user = user(name, 30_000);
        accountService.open(user.id());
        String email = emailOf(user);

        for (String keyword : List.of(name, email, email.toUpperCase(), " " + email.substring(0, 20))) {
            search(keyword)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.members", hasSize(1)))
                    .andExpect(jsonPath("$.members[0].memberId").value(user.id()))
                    .andExpect(jsonPath("$.members[0].email").value(email))
                    .andExpect(jsonPath("$.members[0].status").value("ACTIVE"))
                    .andExpect(jsonPath("$.members[0].accountCount").value(2))
                    .andExpect(jsonPath("$.members[0].totalBalance").value(30_000))
                    .andExpect(jsonPath("$.members[0].passwordHash").doesNotExist())
                    .andExpect(jsonPath("$.hasNext").value(false));
        }
        // 와일드카드도 글자 그대로 찾는다.
        search("%").andExpect(jsonPath("$.members", hasSize(0)));
        // 계좌가 없는 회원도 나온다.
        search(emailOf(admin))
                .andExpect(jsonPath("$.members[0].accountCount").value(0))
                .andExpect(jsonPath("$.members[0].totalBalance").value(0));
    }

    @Test
    @DisplayName("상태로 거르고 커서로 이어서 조회한다")
    void filterAndPage() throws Exception {
        String name = UUID.randomUUID().toString().substring(0, 12);
        List<Integer> ids = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ids.addFirst(user(name, 0).id().intValue());
        }
        getAs(admin, "/api/v1/admin/members?size=2&keyword=" + name)
                .andExpect(jsonPath("$.members[*].memberId", contains(ids.get(0), ids.get(1))))
                .andExpect(jsonPath("$.nextCursor").value(ids.get(1)))
                .andExpect(jsonPath("$.hasNext").value(true));
        getAs(admin, "/api/v1/admin/members?size=2&keyword=" + name + "&cursor=" + ids.get(1))
                .andExpect(jsonPath("$.members[*].memberId", contains(ids.get(2))))
                .andExpect(jsonPath("$.nextCursor").isEmpty());

        changeMember(admin, ids.get(1).longValue(), "LOCKED").andExpect(status().isOk());
        getAs(admin, "/api/v1/admin/members?status=LOCKED&keyword=" + name)
                .andExpect(jsonPath("$.members[*].memberId", contains(ids.get(1))));
        getAs(admin, "/api/v1/admin/members?status=UNKNOWN")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        getAs(admin, "/api/v1/admin/members?size=51").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("잠그면 이미 받은 토큰으로도 돈과 설정을 바꿀 수 없고, 받는 것은 된다. 풀면 다시 된다")
    void lockMember() throws Exception {
        User user = user("김한치", 100_000);
        User other = user("박문어", 100_000);
        String email = emailOf(user);
        TokenResponse tokens = authService.login(new LoginRequest(email, PASSWORD));

        changeMember(admin, user.id(), "LOCKED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LOCKED"))
                .andExpect(jsonPath("$.accounts[0].accountNo").value(user.accountNo()));

        ChargeRequest charge = new ChargeRequest(user.accountNo(), 1_000L);
        TransferRequest transfer = new TransferRequest(user.accountNo(), other.accountNo(), 1_000L, null);
        for (ResultActions rejected : List.of(
                postAs(user, "/api/v1/charges", charge),
                postAs(user, "/api/v1/transfers", transfer),
                postAs(user, "/api/v1/accounts", ""),
                patchAs(user, "/api/v1/accounts/" + user.accountNo() + "/daily-limit", Map.of("dailyLimit", 1_000)),
                postAs(user, "/api/v1/auth/login", Map.of("email", email, "password", PASSWORD)))) {
            rejected.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("MEMBER_LOCKED"));
        }
        Map<String, String> refresh = Map.of("refreshToken", tokens.refreshToken());
        postAs(user, "/api/v1/auth/refresh", refresh).andExpect(status().isUnauthorized());
        transfer(other, user, 1_000);
        assertThat(balance(user)).isEqualTo(101_000);

        changeMember(admin, user.id(), "ACTIVE").andExpect(jsonPath("$.status").value("ACTIVE"));
        // 잠그기 전에 받은 Refresh Token은 풀어도 되살아나지 않는다.
        postAs(user, "/api/v1/auth/refresh", refresh).andExpect(status().isUnauthorized());
        postAs(user, "/api/v1/transfers", transfer).andExpect(status().isCreated());
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("동결한 계좌는 충전, 송금, 입금이 막히고 풀면 다시 된다")
    void freezeAccount() throws Exception {
        User user = user("김한치", 100_000);
        User other = user("박문어", 100_000);
        changeAccount(admin, user.accountNo(), "FROZEN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountNo").value(user.accountNo()))
                .andExpect(jsonPath("$.status").value("FROZEN"));

        for (ResultActions rejected : List.of(
                postAs(user, "/api/v1/charges", new ChargeRequest(user.accountNo(), 1_000L)),
                postAs(user, "/api/v1/transfers",
                        new TransferRequest(user.accountNo(), other.accountNo(), 1_000L, null)),
                postAs(other, "/api/v1/transfers",
                        new TransferRequest(other.accountNo(), user.accountNo(), 1_000L, null)))) {
            rejected.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ACCOUNT_FROZEN"));
        }
        assertThat(balance(user)).isEqualTo(100_000);

        changeAccount(admin, user.accountNo(), "ACTIVE").andExpect(status().isOk());
        transfer(user, other, 1_000);
        assertThat(balance(user)).isEqualTo(100_000 - 1_000 - FEE);
    }

    @Test
    @DisplayName("바뀐 것만 누가, 누구를, 왜 바꿨는지 최신순으로 남긴다")
    void auditLogs() throws Exception {
        User user = user("김한치", 0);
        changeMember(admin, user.id(), "LOCKED");
        changeMember(admin, user.id(), "LOCKED").andExpect(status().isOk());
        changeAccount(admin, user.accountNo(), "FROZEN");
        changeAccount(admin, user.accountNo(), "FROZEN").andExpect(status().isOk());
        changeAccount(admin, user.accountNo(), "ACTIVE");
        changeMember(admin, user.id(), "ACTIVE");

        String path = "/api/v1/admin/audit-logs?memberId=" + user.id();
        getAs(admin, path)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs[*].action", contains(
                        "MEMBER_UNLOCK", "ACCOUNT_UNFREEZE", "ACCOUNT_FREEZE", "MEMBER_LOCK")))
                .andExpect(jsonPath("$.logs[0].adminId").value(admin.id()))
                .andExpect(jsonPath("$.logs[0].adminName").value("박관리"))
                .andExpect(jsonPath("$.logs[0].memberName").value("김한치"))
                .andExpect(jsonPath("$.logs[0].accountNo").isEmpty())
                .andExpect(jsonPath("$.logs[0].reason").value("테스트 사유"))
                .andExpect(jsonPath("$.logs[1].accountNo").value(user.accountNo()))
                .andExpect(jsonPath("$.hasNext").value(false));
        getAs(admin, path + "&size=3")
                .andExpect(jsonPath("$.logs", hasSize(3)))
                .andExpect(jsonPath("$.hasNext").value(true));
        getAs(admin, "/api/v1/admin/audit-logs?size=1")
                .andExpect(jsonPath("$.logs[0].memberId").value(user.id()));
    }

    @Test
    @DisplayName("관리자는 잠글 수 없고, 없는 대상과 빈 사유는 거절한다")
    void rejected() throws Exception {
        User user = user("김한치", 0);
        changeMember(admin, admin.id(), "LOCKED")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ADMIN_NOT_LOCKABLE"));
        changeMember(admin, Long.MAX_VALUE, "LOCKED")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
        getAs(admin, "/api/v1/admin/members/" + Long.MAX_VALUE).andExpect(status().isNotFound());
        // 시스템 계좌는 동결할 수 없다.
        changeAccount(admin, "000000000001", "FROZEN")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        patchAs(admin, "/api/v1/admin/members/" + user.id() + "/status", Map.of("status", "LOCKED", "reason", " "))
                .andExpect(status().isBadRequest());
        patchAs(admin, "/api/v1/admin/members/" + user.id() + "/status", Map.of("status", "GONE", "reason", "사유"))
                .andExpect(status().isBadRequest());
        getAs(admin, "/api/v1/admin/members/" + user.id()).andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    @DisplayName("송금이 몰리는 중에 동결해도, 동결 응답 뒤에는 잔액이 바뀌지 않는다")
    void freezeDuringTransfers() throws Exception {
        User user = user("김한치", 1_000_000);
        User other = user("박문어", 0);
        long[] frozenBalance = new long[1];
        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            tasks.add(() -> transfer(user, other, 1_000));
            if (i == 20) {
                tasks.add(() -> {
                    freeze(user);
                    frozenBalance[0] = balance(user);
                });
            }
        }
        runConcurrently(tasks);
        assertThat(balance(user)).isEqualTo(frozenBalance[0]);
        assertLedgerConsistent();
    }

    private void freeze(User user) {
        try {
            changeAccount(admin, user.accountNo(), "FROZEN").andExpect(status().isOk());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private ResultActions search(String keyword) throws Exception {
        return mvc.perform(get("/api/v1/admin/members").param("keyword", keyword)
                .header("Authorization", "Bearer " + admin.token()));
    }

    private ResultActions changeMember(User actor, Long memberId, String status) throws Exception {
        return patchAs(actor, "/api/v1/admin/members/" + memberId + "/status",
                Map.of("status", status, "reason", "테스트 사유"));
    }

    private ResultActions changeAccount(User actor, String accountNo, String status) throws Exception {
        return patchAs(actor, "/api/v1/admin/accounts/" + accountNo + "/status",
                Map.of("status", status, "reason", "테스트 사유"));
    }

    private String emailOf(User user) {
        return jdbc.sql("select email from member where id = ?").param(user.id()).query(String.class).single();
    }
}
