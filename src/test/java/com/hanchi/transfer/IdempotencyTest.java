package com.hanchi.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.MoneyTest;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.common.idempotency.IdempotentResult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class IdempotencyTest extends MoneyTest {

    private static final String REPLAYED = "Idempotency-Replayed";

    @Test
    @DisplayName("같은 키로 다시 보내면 송금하지 않고 최초 응답을 글자 그대로 돌려준다")
    void replay() throws Exception {
        User from = user("김한치", 100_000);
        User to = user("홍길동", 0);
        String key = newKey();
        TransferRequest request = new TransferRequest(from.accountNo(), to.accountNo(), 1_000L, "점심값");

        String first = content(postAs(from, key, "/api/v1/transfers", request)
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(REPLAYED)));
        // 그 사이 계좌가 동결돼도 이미 끝난 송금의 응답은 같아야 한다.
        jdbc.sql("update account set status = 'FROZEN' where account_no = ?").param(from.accountNo()).update();
        String second = content(postAs(from, key, "/api/v1/transfers", request)
                .andExpect(status().isCreated())
                .andExpect(header().string(REPLAYED, "true")));

        assertThat(second).isEqualTo(first);
        assertThat(balance(to)).isEqualTo(1_000);
    }

    @Test
    @DisplayName("수수료를 없애기 전에 저장한 응답도 같은 키로 다시 받을 수 있다")
    void replayOldResponse() throws Exception {
        User from = user("김한치", 100_000);
        User to = user("홍길동", 0);
        String key = newKey();
        TransferRequest request = new TransferRequest(from.accountNo(), to.accountNo(), 1_000L, null);
        postAs(from, key, "/api/v1/transfers", request).andExpect(status().isCreated());
        jdbc.sql("""
                update idempotency_key set response_body = json_set(response_body, '$.fee', 500)
                where member_id = ? and idem_key = ?""").param(from.id()).param(key).update();

        postAs(from, key, "/api/v1/transfers", request)
                .andExpect(status().isCreated())
                .andExpect(header().string(REPLAYED, "true"));
        assertThat(balance(to)).isEqualTo(1_000);
    }

    @Test
    @DisplayName("충전도 같은 키로는 한 번만 처리한다")
    void replayCharge() throws Exception {
        User user = user("김한치", 0);
        String key = newKey();
        ChargeRequest request = new ChargeRequest(user.accountNo(), 1_000L);
        String first = content(postAs(user, key, "/api/v1/charges", request).andExpect(status().isCreated()));
        String second = content(postAs(user, key, "/api/v1/charges", request)
                .andExpect(header().string(REPLAYED, "true")));
        assertThat(second).isEqualTo(first);
        assertThat(balance(user)).isEqualTo(1_000);
    }

    @Test
    @DisplayName("키가 없거나 형식이 잘못되면 거절한다")
    void invalidKey() throws Exception {
        User user = user("김한치", 0);
        String body = jsonMapper.writeValueAsString(new ChargeRequest(user.accountNo(), 1_000L));
        mvc.perform(post("/api/v1/charges").header("Authorization", "Bearer " + user.token())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
        postAs(user, "a".repeat(65), "/api/v1/charges", body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        assertThat(balance(user)).isZero();
    }

    @Test
    @DisplayName("같은 키로 다른 내용을 보내면 422, 대소문자가 다르거나 다른 회원이 쓰면 별개의 키다")
    void reusedKey() throws Exception {
        User user = user("김한치", 0);
        User other = user("홍길동", 0);
        postAs(user, "Key-a", "/api/v1/charges", new ChargeRequest(user.accountNo(), 1_000L))
                .andExpect(status().isCreated());
        postAs(user, "Key-a", "/api/v1/charges", new ChargeRequest(user.accountNo(), 2_000L))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        postAs(user, "key-A", "/api/v1/charges", new ChargeRequest(user.accountNo(), 2_000L))
                .andExpect(status().isCreated());
        postAs(other, "Key-a", "/api/v1/charges", new ChargeRequest(other.accountNo(), 500L))
                .andExpect(status().isCreated());
        assertThat(balance(user)).isEqualTo(3_000);
        assertThat(balance(other)).isEqualTo(500);
    }

    @Test
    @DisplayName("같은 키로 동시에 100번 보내면 한 번만 송금하고 모두 같은 응답을 받는다")
    void concurrentSuccess() throws Exception {
        User from = user("김한치", 1_000_000);
        User to = user("홍길동", 0);
        String key = newKey();
        Queue<IdempotentResult<TransferResponse>> results = new ConcurrentLinkedQueue<>();
        long deadlocksBefore = deadlocks();

        assertThat(runConcurrently(Collections.nCopies(100, () -> results.add(send(from, to, key))))).isEmpty();

        assertThat(deadlocks()).isEqualTo(deadlocksBefore);
        assertThat(results).hasSize(100);
        assertThat(results.stream().filter(result -> !result.replayed())).hasSize(1);
        assertThat(results.stream().map(IdempotentResult::response).distinct()).hasSize(1);
        assertThat(balance(to)).isEqualTo(1_000);
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("거절될 요청을 같은 키로 동시에 100번 보내도 데드락이 없고, 충전 후 같은 키로 보낼 수 있다")
    void concurrentRejection() throws Exception {
        User from = user("김한치", 999);
        User to = user("홍길동", 0);
        String key = newKey();
        long deadlocksBefore = deadlocks();

        assertThat(runConcurrently(Collections.nCopies(100, () -> send(from, to, key))))
                .isEqualTo(Map.of(ErrorCode.INSUFFICIENT_BALANCE, 100));

        assertThat(deadlocks()).isEqualTo(deadlocksBefore);
        chargeService.charge(from.id(), newKey(), new ChargeRequest(from.accountNo(), 500L));
        assertThat(send(from, to, key).replayed()).isFalse();
        assertThat(balance(to)).isEqualTo(1_000);
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("같은 키를 서로 다른 출금 계좌로 동시에 보내면 하나만 성공하고 나머지는 422다")
    void concurrentDifferentAccounts() throws Exception {
        User first = user("김한치", 100_000);
        User second = new User(first.id(), first.token(), accountService.open(first.id()).accountNo());
        chargeService.charge(second.id(), newKey(), new ChargeRequest(second.accountNo(), 100_000L));
        User to = user("홍길동", 0);

        for (int round = 1; round <= 20; round++) {
            String key = newKey();
            List<Runnable> tasks = new ArrayList<>();
            tasks.add(() -> send(first, to, key));
            tasks.add(() -> send(second, to, key));
            assertThat(runConcurrently(tasks)).isEqualTo(Map.of(ErrorCode.IDEMPOTENCY_KEY_REUSED, 1));
            assertThat(balance(to)).isEqualTo(round * 1_000L);
        }
        assertLedgerConsistent();
    }

    private IdempotentResult<TransferResponse> send(User from, User to, String key) {
        return transferService.transfer(
                from.id(), key, new TransferRequest(from.accountNo(), to.accountNo(), 1_000L, null));
    }

    private static String content(ResultActions actions) throws Exception {
        return actions.andReturn().getResponse().getContentAsString();
    }
}
