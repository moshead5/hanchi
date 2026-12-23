package com.hanchi.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.IntegrationTest;
import com.hanchi.common.error.BusinessException;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

class AuthApiTest extends IntegrationTest {

    private static final String PASSWORD = "passw0rd!";

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    AuthService authService;

    @Test
    @DisplayName("가입하면 비밀번호는 BCrypt 해시로, 시각은 KST로 저장된다")
    void signUp() throws Exception {
        String email = newEmail();
        signUp(email, PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberId").isNumber())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.name").value("김한치"))
                .andExpect(jsonPath("$.password").doesNotExist());

        Map<String, Object> row = jdbc.sql(
                "select password_hash, role, status, cast(created_at as char) created_at from member where email = ?")
                .param(email).query().singleRow();
        assertThat((String) row.get("password_hash")).startsWith("$2").doesNotContain(PASSWORD);
        assertThat(row).containsEntry("role", "USER").containsEntry("status", "ACTIVE");
        LocalDateTime stored = LocalDateTime.parse(((String) row.get("created_at")).replace(' ', 'T'));
        assertThat(Duration.between(stored, LocalDateTime.now(ZoneId.of("Asia/Seoul"))).abs())
                .isLessThan(Duration.ofMinutes(1));
    }

    @Test
    @DisplayName("대소문자만 다른 이메일도 중복으로 본다")
    void duplicatedEmail() throws Exception {
        String email = newEmail();
        signUp(email, PASSWORD).andExpect(status().isCreated());
        signUp(email.toUpperCase(), PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_DUPLICATED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"short1", "onlyletters", "12345678", "비밀번호비밀번호a1"})
    @DisplayName("규칙에 맞지 않는 비밀번호는 거절한다")
    void invalidPassword(String password) throws Exception {
        signUp(newEmail(), password)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.traceId").value(matchesPattern("[0-9a-f]{32}")));
    }

    @Test
    @DisplayName("깨진 JSON도 공통 오류 형식으로 응답한다")
    void malformedJson() throws Exception {
        mvc.perform(post("/api/v1/members").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    @DisplayName("없는 이메일과 틀린 비밀번호는 같은 오류를 준다")
    void loginFailed() throws Exception {
        String email = newEmail();
        signUp(email, PASSWORD);
        for (Map<String, String> body : List.of(
                Map.of("email", email, "password", "wrongpass1"),
                Map.of("email", newEmail(), "password", PASSWORD))) {
            postJson("/api/v1/auth/login", body)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("LOGIN_FAILED"));
        }
    }

    @Test
    @DisplayName("잠긴 회원은 비밀번호가 맞을 때만 잠김을 알려준다")
    void lockedMember() throws Exception {
        String email = newEmail();
        signUp(email, PASSWORD);
        jdbc.sql("update member set status = 'LOCKED' where email = ?").param(email).update();

        postJson("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_LOCKED"));
        postJson("/api/v1/auth/login", Map.of("email", email, "password", "wrongpass1"))
                .andExpect(jsonPath("$.code").value("LOGIN_FAILED"));
    }

    @Test
    @DisplayName("폐기된 토큰을 다시 쓰면 그 회원의 토큰이 모두 폐기된다")
    void refreshTokenReuse() throws Exception {
        Tokens first = signUpAndLogin();
        Tokens second = tokens(refresh(first.refresh())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(900)));
        assertThat(second.refresh()).isNotEqualTo(first.refresh());

        refresh(first.refresh())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
        refresh(second.refresh())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    @DisplayName("만료된 토큰은 거절하되 다른 토큰은 폐기하지 않는다")
    void expiredRefreshToken() throws Exception {
        String email = newEmail();
        signUp(email, PASSWORD);
        Tokens expired = login(email);
        Tokens alive = login(email);
        jdbc.sql("update refresh_token set expires_at = '2020-01-01' where token_hash = ?")
                .param(RefreshToken.hash(expired.refresh())).update();

        refresh(expired.refresh()).andExpect(status().isUnauthorized());
        refresh(alive.refresh()).andExpect(status().isOk());
    }

    @Test
    @DisplayName("같은 토큰으로 동시에 재발급하면 한 번만 성공하고 남는 토큰이 없다")
    void concurrentRefresh() throws Exception {
        Tokens tokens = signUpAndLogin();
        int threads = 20;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            Callable<Boolean> task = () -> {
                start.await();
                try {
                    authService.refresh(tokens.refresh());
                    return true;
                } catch (BusinessException e) {
                    return false;
                }
            };
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(task));
            }
            start.countDown();
            int success = 0;
            for (Future<Boolean> result : results) {
                success += result.get() ? 1 : 0;
            }
            assertThat(success).isEqualTo(1);
        }
        assertThat(jdbc.sql("""
                select count(*) from refresh_token where revoked_at is null and member_id =
                    (select member_id from refresh_token where token_hash = ?)""")
                .param(RefreshToken.hash(tokens.refresh())).query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("로그아웃한 토큰으로는 재발급할 수 없다")
    void logout() throws Exception {
        Tokens tokens = signUpAndLogin();
        logout(tokens.access(), tokens.refresh()).andExpect(status().isNoContent());
        refresh(tokens.refresh()).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("다른 회원의 토큰은 로그아웃시킬 수 없다")
    void logoutOthersToken() throws Exception {
        Tokens attacker = signUpAndLogin();
        Tokens victim = signUpAndLogin();
        logout(attacker.access(), victim.refresh()).andExpect(status().isNoContent());
        refresh(victim.refresh()).andExpect(status().isOk());
    }

    @Test
    @DisplayName("토큰이 없으면 401, 일반 회원이 관리자 경로를 부르면 403이다")
    void authorization() throws Exception {
        mvc.perform(get("/api/v1/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
        mvc.perform(get("/api/v1/accounts").header("Authorization", "Bearer broken"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get("/api/v1/admin/settlements")
                        .header("Authorization", "Bearer " + signUpAndLogin().access()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("내 정보는 로그인한 본인 것만 준다")
    void myInfo() throws Exception {
        String email = newEmail();
        signUp(email, PASSWORD).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/members/me").header("Authorization", "Bearer " + login(email).access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").isNumber())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.name").value("김한치"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(get("/api/v1/members/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("5번 틀리면 맞는 비밀번호도 막지만, 다른 곳에서 접속한 본인은 로그인할 수 있다")
    void blockPasswordGuessing() throws Exception {
        String email = newEmail();
        signUp(email, PASSWORD);
        String attacker = randomIp();
        for (int i = 0; i < 5; i++) {
            postJson("/api/v1/auth/login", Map.of("email", email, "password", "wrongpass1"), attacker)
                    .andExpect(jsonPath("$.code").value("LOGIN_FAILED"));
        }
        // 대소문자를 바꿔도 같은 이메일로 센다.
        postJson("/api/v1/auth/login", Map.of("email", email.toUpperCase(), "password", PASSWORD), attacker)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", matchesPattern("[0-9]+")))
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.message").value("요청이 너무 많습니다. 15분 후 다시 시도해 주세요."));
        postJson("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), randomIp())
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("로그인에 성공하면 틀린 횟수를 처음부터 다시 센다")
    void resetAfterSuccess() throws Exception {
        String email = newEmail();
        signUp(email, PASSWORD);
        String ip = randomIp();
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < 4; i++) {
                postJson("/api/v1/auth/login", Map.of("email", email, "password", "wrongpass1"), ip)
                        .andExpect(status().isUnauthorized());
            }
            postJson("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), ip)
                    .andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("이메일을 바꿔 가며 대입해도 한 IP에서 분당 20번까지만 받는다")
    void limitLoginPerIp() throws Exception {
        String ip = randomIp();
        for (int i = 0; i < 20; i++) {
            postJson("/api/v1/auth/login", Map.of("email", newEmail(), "password", PASSWORD), ip)
                    .andExpect(status().isUnauthorized());
        }
        postJson("/api/v1/auth/login", Map.of("email", newEmail(), "password", PASSWORD), ip)
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("한 IP에서 시간당 10번까지만 가입할 수 있다")
    void limitSignUpPerIp() throws Exception {
        String ip = randomIp();
        for (int i = 0; i < 10; i++) {
            postJson("/api/v1/members", Map.of("email", newEmail(), "password", PASSWORD, "name", "김한치"), ip)
                    .andExpect(status().isCreated());
        }
        postJson("/api/v1/members", Map.of("email", newEmail(), "password", PASSWORD, "name", "김한치"), ip)
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("비슷하게 생긴 글자로 바꾼 이메일은 다른 이메일이다")
    void similarEmail() throws Exception {
        String email = "a" + newEmail();
        signUp(email, PASSWORD);
        postJson("/api/v1/auth/login", Map.of("email", "á" + email.substring(1), "password", PASSWORD))
                .andExpect(status().isUnauthorized());
    }

    private record Tokens(String access, String refresh) {
    }

    private static String randomIp() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return "10.%d.%d.%d".formatted(random.nextInt(256), random.nextInt(256), random.nextInt(256));
    }

    private static String newEmail() {
        return UUID.randomUUID() + "@example.com";
    }

    private Tokens signUpAndLogin() throws Exception {
        String email = newEmail();
        signUp(email, PASSWORD).andExpect(status().isCreated());
        return login(email);
    }

    private ResultActions signUp(String email, String password) throws Exception {
        return postJson("/api/v1/members", Map.of("email", email, "password", password, "name", "김한치"));
    }

    private Tokens login(String email) throws Exception {
        return tokens(postJson("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isOk()));
    }

    private ResultActions refresh(String token) throws Exception {
        return postJson("/api/v1/auth/refresh", Map.of("refreshToken", token));
    }

    private ResultActions logout(String accessToken, String refreshToken) throws Exception {
        return mvc.perform(post("/api/v1/auth/logout")
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(Map.of("refreshToken", refreshToken))));
    }

    private ResultActions postJson(String path, Map<String, String> body) throws Exception {
        return postJson(path, body, randomIp());
    }

    /** 다른 테스트의 횟수 제한에 걸리지 않도록 접속자를 정해서 보낸다. */
    private ResultActions postJson(String path, Map<String, String> body, String clientIp) throws Exception {
        return mvc.perform(post(path)
                .with(request -> {
                    request.setRemoteAddr(clientIp);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body)));
    }

    private static Tokens tokens(ResultActions actions) throws Exception {
        String body = actions.andReturn().getResponse().getContentAsString();
        return new Tokens(JsonPath.read(body, "$.accessToken"), JsonPath.read(body, "$.refreshToken"));
    }
}
