package com.hanchi.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.MoneyTest;
import com.hanchi.auth.ChangePasswordRequest;
import com.hanchi.auth.LoginRequest;
import com.hanchi.auth.TokenResponse;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class MyPageApiTest extends MoneyTest {

    private static final String NEW_PASSWORD = "newpassw0rd!";

    @Test
    @DisplayName("이름을 바꾸면 앞뒤 공백을 빼고 저장하고, 이메일과 권한은 요청에 넣어도 바뀌지 않는다")
    void changeName() throws Exception {
        User user = user("김한치", 0);
        String email = email(user);
        patchAs(user, "/api/v1/members/me",
                "{\"name\": \"  박문어 \", \"email\": \"other@example.com\", \"role\": \"ADMIN\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("박문어"));
        getAs(user, "/api/v1/members/me")
                .andExpect(jsonPath("$.name").value("박문어"))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"\"", "\"김\"", "\" 김 \"", "\"     \""})
    @DisplayName("공백을 빼고 2자가 안 되는 이름은 거절한다")
    void invalidName(String name) throws Exception {
        User user = user("김한치", 0);
        patchAs(user, "/api/v1/members/me", "{\"name\": " + name + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        assertThat(memberService.getMyInfo(user.id()).name()).isEqualTo("김한치");
    }

    @Test
    @DisplayName("잠긴 회원은 이름과 비밀번호를 바꿀 수 없다")
    void lockedMember() throws Exception {
        User user = user("김한치", 0);
        jdbc.sql("update member set status = 'LOCKED' where id = ?").param(user.id()).update();
        patchAs(user, "/api/v1/members/me", "{\"name\": \"박문어\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_LOCKED"));
        changePassword(user, PASSWORD, NEW_PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_LOCKED"));
    }

    @Test
    @DisplayName("비밀번호를 바꾸면 새 비밀번호로만 로그인된다")
    void changePassword() throws Exception {
        User user = user("김한치", 0);
        String email = email(user);
        changePassword(user, PASSWORD, NEW_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty());
        assertRejected(() -> authService.login(new LoginRequest(email, PASSWORD)), ErrorCode.LOGIN_FAILED);
        assertThat(authService.login(new LoginRequest(email, NEW_PASSWORD)).accessToken()).isNotEmpty();
    }

    @Test
    @DisplayName("비밀번호를 바꾸면 다른 기기는 로그아웃되고, 그 기기가 예전 토큰을 보내도 이 기기의 로그인은 유지된다")
    void logoutOtherDevices() {
        User user = user("김한치", 0);
        TokenResponse other = authService.login(new LoginRequest(email(user), PASSWORD));
        TokenResponse mine = authService.changePassword(
                user.id(), new ChangePasswordRequest(PASSWORD, NEW_PASSWORD));

        assertRejected(() -> authService.refresh(other.refreshToken()), ErrorCode.TOKEN_INVALID);
        assertThat(authService.refresh(mine.refreshToken()).accessToken()).isNotEmpty();
    }

    @Test
    @DisplayName("지금 비밀번호가 틀리거나, 새 비밀번호가 규칙에 맞지 않거나 지금과 같으면 거절한다")
    void rejectPassword() throws Exception {
        User user = user("김한치", 0);
        TokenResponse other = authService.login(new LoginRequest(email(user), PASSWORD));
        changePassword(user, "wrongpass1", NEW_PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_MISMATCH"));
        for (String invalid : List.of("short1", "onlyletters", "비밀번호비밀번호a1", PASSWORD)) {
            changePassword(user, PASSWORD, invalid)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        // 거절된 요청은 다른 기기의 로그인을 풀지 않는다.
        assertThat(authService.refresh(other.refreshToken()).accessToken()).isNotEmpty();
    }

    @Test
    @DisplayName("비밀번호를 틀린 횟수는 한도를 올릴 때와 합쳐서 센다")
    void sharePasswordFailures() throws Exception {
        User user = user("김한치", 0);
        String limitPath = "/api/v1/accounts/" + user.accountNo() + "/daily-limit";
        for (int i = 0; i < 3; i++) {
            patchAs(user, limitPath, "{\"dailyLimit\": 10000000, \"password\": \"wrongpass1\"}")
                    .andExpect(status().isForbidden());
        }
        for (int i = 0; i < 2; i++) {
            changePassword(user, "wrongpass1", NEW_PASSWORD).andExpect(status().isForbidden());
        }
        changePassword(user, PASSWORD, NEW_PASSWORD).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("동시에 비밀번호를 바꾸면 한 요청만 성공한다")
    void changePasswordConcurrently() throws Exception {
        User user = user("김한치", 0);
        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String next = NEW_PASSWORD + i;
            tasks.add(() -> authService.changePassword(user.id(), new ChangePasswordRequest(PASSWORD, next)));
        }
        assertThat(runConcurrently(tasks)).isEqualTo(Map.of(ErrorCode.PASSWORD_MISMATCH, 3));
        assertThat(jdbc.sql("select count(*) from refresh_token where member_id = ?")
                .param(user.id()).query(Integer.class).single()).isOne();
    }

    private String email(User user) {
        return memberService.getMyInfo(user.id()).email();
    }

    private ResultActions changePassword(User user, String current, String next) throws Exception {
        return mvc.perform(put("/api/v1/auth/password")
                .header("Authorization", "Bearer " + user.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(new ChangePasswordRequest(current, next))));
    }

    private static void assertRejected(Runnable task, ErrorCode code) {
        assertThatThrownBy(task::run).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.errorCode()).isEqualTo(code));
    }
}
