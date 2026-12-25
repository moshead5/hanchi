package com.hanchi.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.account.AccountResponse;
import com.hanchi.account.AccountService;
import com.hanchi.auth.AuthService;
import com.hanchi.auth.LoginRequest;
import com.hanchi.member.MemberService;
import com.hanchi.member.SignUpRequest;
import com.hanchi.transfer.ChargeRequest;
import com.hanchi.transfer.ChargeService;
import com.hanchi.transfer.TransferRequest;
import com.hanchi.transfer.TransferService;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.testcontainers.mysql.MySQLContainer;

/** 테스트 회원이 있는 서버를 그대로 띄운다. 공용 DB에 만들면 다른 테스트가 깨지므로 DB를 따로 쓴다. */
@SpringBootTest(properties = "hanchi.demo.password=" + TrialApiTest.DEMO_PASSWORD)
@AutoConfigureMockMvc
class TrialApiTest {

    static final String DEMO_PASSWORD = "demo-passw0rd";
    private static final String PASSWORD = "passw0rd!";
    private static final Set<String> PUBLIC = Set.of("POST /api/v1/members", "POST /api/v1/auth/login",
            "POST /api/v1/auth/refresh", "POST " + TrialController.PATH);

    @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    static {
        MYSQL.start();
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MemberService memberService;

    @Autowired
    AuthService authService;

    @Autowired
    AccountService accountService;

    @Autowired
    ChargeService chargeService;

    @Autowired
    TransferService transferService;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mappings;

    @Test
    @DisplayName("회원 체험은 비밀번호 없이 시작하고, 받은 계좌로 바로 송금할 수 있다")
    void memberCanTransfer() throws Exception {
        String body = start("USER").andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.accessToken");
        String accounts = read(token, "/api/v1/accounts");
        String from = JsonPath.read(accounts, "$.accounts[0].accountNo");

        write(token, post("/api/v1/charges"), """
                {"accountNo":"%s","amount":10000}""".formatted(from)).andExpect(status().isCreated());
        write(token, post("/api/v1/transfers"), """
                {"fromAccountNo":"%s","toAccountNo":"%s","amount":1000}"""
                .formatted(from, JsonPath.<String>read(body, "$.receiverAccountNo"))).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("체험으로는 허용한 것 말고는 아무것도 바꿀 수 없다. 새로 만든 API도 적기 전에는 막힌다")
    void writesAreBlocked() throws Exception {
        assertThat(allowed(token("USER"), false)).containsExactlyInAnyOrder(
                "POST /api/v1/charges", "POST /api/v1/transfers", "POST /api/v1/notifications/read",
                "POST /api/v1/accounts/{accountNo}/card", "POST /api/v1/accounts/{accountNo}/train-login");
        assertThat(allowed(token("ADMIN"), false)).isEmpty();
    }

    @Test
    @DisplayName("회원 체험은 관리자 화면을 볼 수 없고, 관리자 체험도 테스트 회원의 비밀번호는 볼 수 없다")
    void adminReads() throws Exception {
        assertThat(allowed(token("USER"), true)).noneMatch(api -> api.contains("/admin/"));
        assertThat(allowed(token("ADMIN"), true)).filteredOn(api -> api.contains("/admin/"))
                .containsExactlyInAnyOrder(
                        "GET /api/v1/admin/members", "GET /api/v1/admin/members/{memberId}",
                        "GET /api/v1/admin/accounts/{accountNo}/entries", "GET /api/v1/admin/audit-logs",
                        "GET /api/v1/admin/settlements", "GET /api/v1/admin/settlements/{date}",
                        "GET /api/v1/admin/transfer-simulation", "GET /api/v1/admin/server-status",
                        "GET /api/v1/admin/server-status/history");
        getAs(token("ADMIN"), DemoMemberController.PATH)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TRIAL_NOT_ALLOWED"));
        getAs(token("ADMIN"), "/v3/api-docs").andExpect(status().isOk());
        getAs(token("USER"), "/v3/api-docs").andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("관리자 체험에는 가입한 회원과 진짜 관리자의 정보가 나오지 않는다")
    void hidesRealMembers() throws Exception {
        String email = "real-" + UUID.randomUUID() + "@example.com";
        Long realId = memberService.signUp(new SignUpRequest(email, PASSWORD, "진짜회원")).memberId();
        String realAccount = accountService.open(realId).accountNo();
        chargeService.charge(realId, UUID.randomUUID().toString(), new ChargeRequest(realAccount, 50_000L));
        Long demoId = id(DemoDataInitializer.email(1));
        AccountResponse demoAccount = accountService.list(demoId).accounts().getFirst();
        transferService.transfer(realId, UUID.randomUUID().toString(),
                new TransferRequest(realAccount, demoAccount.accountNo(), 1_000L, "안녕"));

        String adminEmail = "admin-" + UUID.randomUUID() + "@example.com";
        memberService.signUp(new SignUpRequest(adminEmail, PASSWORD, "관리자본명"));
        jdbc.sql("update member set role = 'ADMIN' where email = ?").param(adminEmail).update();
        String admin = authService.login(new LoginRequest(adminEmail, PASSWORD)).accessToken();
        Long lastDemo = id(DemoDataInitializer.email(12));
        for (Long memberId : List.of(realId, lastDemo)) {
            for (String status : List.of("LOCKED", "ACTIVE")) {
                write(admin, patch("/api/v1/admin/members/" + memberId + "/status"), """
                        {"status":"%s","reason":"진짜회원 신고"}""".formatted(status)).andExpect(status().isOk());
            }
        }
        LocalDate date = LocalDate.of(2020, 1, 1);
        jdbc.sql("""
                insert into daily_settlement (business_date, status, charge_amount, transfer_count, transfer_amount,
                    reversal_amount, fee_amount, debit_total, credit_total, started_at)
                values (?, 'MISMATCH', 0, 0, 0, 0, 0, 0, 0, now())""").param(date).update();
        jdbc.sql("""
                insert into reconciliation_diff
                    (settlement_id, check_type, account_id, expected, actual, resolution, resolved_at)
                select s.id, 'V3', a.id, 1, 2, '진짜회원 계좌', now() from daily_settlement s, account a
                where s.business_date = ? and a.account_no = ?""").param(date).param(realAccount).update();

        String trial = token("ADMIN");
        List<String> bodies = new ArrayList<>();
        for (String path : List.of("/api/v1/members/me", "/api/v1/admin/members?size=50",
                "/api/v1/admin/audit-logs?size=50", "/api/v1/admin/audit-logs?memberId=" + realId,
                "/api/v1/admin/members/" + demoId, "/api/v1/admin/settlements/" + date,
                "/api/v1/admin/settlements?from=2020-01-01&to=2020-01-02",
                "/api/v1/admin/accounts/" + demoAccount.accountNo() + "/entries?size=50")) {
            bodies.add(read(trial, path));
        }
        assertThat(bodies).allSatisfy(body -> assertThat(body)
                .doesNotContain(email, adminEmail, "진짜회원", "관리자본명", realAccount, DEMO_PASSWORD));
        assertThat(bodies.get(5)).contains(realAccount.substring(0, 4) + "****" + realAccount.substring(8));

        getAs(trial, "/api/v1/admin/members?size=50")
                .andExpect(jsonPath("$.members", hasSize(DemoDataInitializer.NAMES.size())));
        // 잠금과 풀기 두 건은 테스트 회원 것만 보인다.
        getAs(trial, "/api/v1/admin/audit-logs?size=50").andExpect(jsonPath("$.logs", hasSize(2)));
        getAs(trial, "/api/v1/admin/members?keyword=" + email).andExpect(jsonPath("$.members", hasSize(0)));
        getAs(trial, "/api/v1/admin/members/" + realId).andExpect(status().isNotFound());
        getAs(trial, "/api/v1/admin/accounts/" + realAccount + "/entries").andExpect(status().isNotFound());
        // 진짜 관리자에게는 그대로 보인다.
        getAs(admin, "/api/v1/admin/members/" + realId).andExpect(jsonPath("$.email").value(email));
        assertThat(read(admin, "/api/v1/admin/settlements/" + date)).contains(realAccount, "진짜회원 계좌");
        assertThat(read(admin, "/api/v1/admin/audit-logs?memberId=" + realId)).contains("진짜회원 신고", "관리자본명");
    }

    @Test
    @DisplayName("앞사람이 1일 한도를 다 썼거나 회원이 잠겼으면 다음 테스트 회원으로 시작한다")
    void skipsUsedUpMember() throws Exception {
        assertThat(startedEmail()).isEqualTo(DemoDataInitializer.email(1));
        String limit = "update account set daily_limit = ? where member_id = (select id from member where email = ?)";
        jdbc.sql(limit).param(1).param(DemoDataInitializer.email(1)).update();
        jdbc.sql("update member set status = 'LOCKED' where email = ?").param(DemoDataInitializer.email(2)).update();
        try {
            assertThat(startedEmail()).isEqualTo(DemoDataInitializer.email(3));
        } finally {
            jdbc.sql(limit).param(3_000_000).param(DemoDataInitializer.email(1)).update();
            jdbc.sql("update member set status = 'ACTIVE' where email = ?").param(DemoDataInitializer.email(2)).update();
        }
    }

    @Test
    @DisplayName("한 사람이 받는 사람 확인을 많이 해도 다른 사람의 체험은 막히지 않는다")
    void holderLookupsPerVisitor() throws Exception {
        String token = token("USER");
        for (int i = 0; i < 20; i++) {
            lookUp(token, "192.0.2.1").andExpect(status().isNotFound());
        }
        lookUp(token, "192.0.2.1").andExpect(status().isTooManyRequests());
        lookUp(token, "192.0.2.2").andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("한 IP에서 분당 20번까지 시작할 수 있고, 화면을 고르지 않으면 거절한다")
    void startLimit() throws Exception {
        mvc.perform(post(TrialController.PATH).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        for (int i = 0; i < 20; i++) {
            start("ADMIN", "192.0.2.9").andExpect(status().isOk());
        }
        start("ADMIN", "192.0.2.9").andExpect(status().isTooManyRequests());
    }

    /** 서버에 있는 모든 API를 불러 보고, 권한에서 막히지 않은 것을 모은다. */
    private Set<String> allowed(String token, boolean reads) throws Exception {
        Set<String> allowed = new TreeSet<>();
        for (var mapping : mappings.getHandlerMethods().keySet()) {
            for (RequestMethod method : mapping.getMethodsCondition().getMethods()) {
                for (String path : mapping.getPatternValues()) {
                    String api = method + " " + path;
                    if (!path.startsWith("/api/") || (method == RequestMethod.GET) != reads || PUBLIC.contains(api)) {
                        continue;
                    }
                    // 권한을 통과해도 아무것도 바뀌지 않도록 틀린 값을 보낸다.
                    MockHttpServletResponse response = write(token, request(HttpMethod.valueOf(method.name()),
                            path.replaceAll("\\{\\w+}", "0")), "{}").andReturn().getResponse();
                    // 가맹점 API는 회원의 토큰을 아예 받지 않는다.
                    if (response.getStatus() != 403 && !response.getContentAsString().contains("MERCHANT_KEY_INVALID")) {
                        allowed.add(api);
                    }
                }
            }
        }
        return allowed;
    }

    private Long id(String email) {
        return jdbc.sql("select id from member where email = ?").param(email).query(Long.class).single();
    }

    private String startedEmail() throws Exception {
        return JsonPath.read(read(token("USER"), "/api/v1/members/me"), "$.email");
    }

    private String token(String role) throws Exception {
        return JsonPath.read(start(role).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    /** 횟수 제한에 걸리지 않게 매번 다른 주소에서 시작한다. */
    private ResultActions start(String role) throws Exception {
        return start(role, "2001:db8:" + Integer.toHexString(++visitors) + "::1");
    }

    private static int visitors;

    private ResultActions start(String role, String ip) throws Exception {
        return mvc.perform(post(TrialController.PATH).with(request -> {
            request.setRemoteAddr(ip);
            return request;
        }).contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"" + role + "\"}"));
    }

    private ResultActions lookUp(String token, String ip) throws Exception {
        return mvc.perform(get("/api/v1/accounts/000000000000/holder").with(request -> {
            request.setRemoteAddr(ip);
            return request;
        }).header("Authorization", "Bearer " + token));
    }

    private ResultActions getAs(String token, String path) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + token));
    }

    private String read(String token, String path) throws Exception {
        return getAs(token, path).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private ResultActions write(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
