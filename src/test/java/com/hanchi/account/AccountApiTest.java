package com.hanchi.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.MoneyTest;
import com.hanchi.common.error.ErrorCode;
import java.util.Collections;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

class AccountApiTest extends MoneyTest {

    @Test
    @DisplayName("새 계좌는 잔액 0원, 1일 한도 300만 원으로 시작한다")
    void open() throws Exception {
        User user = user("김한치", 0);
        postAs(user, "/api/v1/accounts", "")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accountNo").isString())
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.dailyLimit").value(3_000_000))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        getAs(user, "/api/v1/accounts")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accounts.length()").value(2))
                .andExpect(jsonPath("$.accounts[0].accountNo").value(user.accountNo()));
    }

    @Test
    @DisplayName("동시에 10번 개설해도 계좌는 3개까지만 생긴다")
    void openConcurrently() throws Exception {
        User user = user("김한치", 0);
        assertThat(runConcurrently(Collections.nCopies(10, () -> accountService.open(user.id()))))
                .isEqualTo(Map.of(ErrorCode.ACCOUNT_LIMIT_EXCEEDED, 8));
        assertThat(accountService.list(user.id()).accounts()).hasSize(3);
    }

    @Test
    @DisplayName("다른 사람 계좌는 없는 계좌와 똑같이 404다")
    void othersAccount() throws Exception {
        User owner = user("김한치", 0);
        User other = user("박문어", 0);
        for (String path : new String[] {"", "/entries"}) {
            getAs(other, "/api/v1/accounts/" + owner.accountNo() + path)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        }
        changeLimit(other, owner.accountNo(), "{\"dailyLimit\": 1000}")
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("한도는 비밀번호 없이 낮출 수 있고, 오늘 보낸 금액보다 낮추면 남은 한도는 0이다")
    void lowerLimit() throws Exception {
        User user = user("김한치", 100_000);
        transfer(user, user("박문어", 0), 50_000);
        getAs(user, "/api/v1/accounts/" + user.accountNo())
                .andExpect(jsonPath("$.remainingLimit").value(2_950_000));

        changeLimit(user, user.accountNo(), "{\"dailyLimit\": 10000}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyLimit").value(10_000))
                .andExpect(jsonPath("$.remainingLimit").value(0));
    }

    @Test
    @DisplayName("한도를 올리려면 비밀번호가 맞아야 한다")
    void raiseLimit() throws Exception {
        User user = user("김한치", 0);
        changeLimit(user, user.accountNo(), "{\"dailyLimit\": 10000000}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        changeLimit(user, user.accountNo(), "{\"dailyLimit\": 10000000, \"password\": \"wrongpass1\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_MISMATCH"));
        assertThat(accountService.get(user.id(), user.accountNo()).dailyLimit()).isEqualTo(3_000_000);

        changeLimit(user, user.accountNo(), "{\"dailyLimit\": 10000000, \"password\": \"" + PASSWORD + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyLimit").value(10_000_000));
    }

    @Test
    @DisplayName("한도를 올릴 때 비밀번호를 5번 틀리면 맞는 비밀번호도 막는다")
    void blockPasswordGuessing() throws Exception {
        User user = user("김한치", 0);
        for (int i = 0; i < 5; i++) {
            changeLimit(user, user.accountNo(), "{\"dailyLimit\": 10000000, \"password\": \"wrongpass1\"}")
                    .andExpect(status().isForbidden());
        }
        changeLimit(user, user.accountNo(), "{\"dailyLimit\": 10000000, \"password\": \"" + PASSWORD + "\"}")
                .andExpect(status().isTooManyRequests());
        assertThat(accountService.get(user.id(), user.accountNo()).dailyLimit()).isEqualTo(3_000_000);
    }

    @Test
    @DisplayName("수취인 확인은 분당 20번까지만 된다")
    void holderLimit() throws Exception {
        User user = user("김한치", 0);
        for (int i = 0; i < 20; i++) {
            getAs(user, "/api/v1/accounts/" + user.accountNo() + "/holder").andExpect(status().isOk());
        }
        getAs(user, "/api/v1/accounts/" + user.accountNo() + "/holder").andExpect(status().isTooManyRequests());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "10000001", "null", "1.5"})
    @DisplayName("범위를 벗어난 한도는 비밀번호가 맞아도 거절한다")
    void invalidLimit(String limit) throws Exception {
        User user = user("김한치", 0);
        changeLimit(user, user.accountNo(), "{\"dailyLimit\": " + limit + ", \"password\": \"" + PASSWORD + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    @DisplayName("수취인 이름은 가려서 주고, 시스템 계좌는 없는 계좌로 본다")
    void holder() throws Exception {
        User user = user("김한치", 0);
        User receiver = user("홍길동", 0);
        getAs(user, "/api/v1/accounts/" + receiver.accountNo() + "/holder")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.holderName").value("홍*동"));
        getAs(user, "/api/v1/accounts/000000000001/holder").andExpect(status().isNotFound());
    }

    private ResultActions changeLimit(
            User user, String accountNo, String body) throws Exception {
        return patchAs(user, "/api/v1/accounts/" + accountNo + "/daily-limit", body);
    }
}
