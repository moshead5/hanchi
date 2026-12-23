package com.hanchi.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

    private record Tokens(String access, String refresh) {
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
        return mvc.perform(post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body)));
    }

    private static Tokens tokens(ResultActions actions) throws Exception {
        String body = actions.andReturn().getResponse().getContentAsString();
        return new Tokens(JsonPath.read(body, "$.accessToken"), JsonPath.read(body, "$.refreshToken"));
    }
}
