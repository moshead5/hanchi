package com.hanchi.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.MoneyTest;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

class TransferApiTest extends MoneyTest {

    @Test
    @DisplayName("충전하면 시스템 현금 차변과 회원 대변이 기록된다")
    void charge() throws Exception {
        User user = user("김한치", 0);
        String body = postAs(user, "/api/v1/charges", new ChargeRequest(user.accountNo(), 100_000L))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("CHARGE"))
                .andExpect(jsonPath("$.balanceAfter").value(100_000))
                .andExpect(jsonPath("$.txNo").value(matchesPattern("[0-9A-HJKMNP-TV-Z]{26}")))
                .andExpect(jsonPath("$.createdAt").value(endsWith("+09:00")))
                .andReturn().getResponse().getContentAsString();

        assertThat(entries(JsonPath.read(body, "$.txNo"))).containsExactly(
                "SYSTEM_CASH DEBIT 100000 null", "USER CREDIT 100000 100000");
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("수수료 없이 잔액 전액을 보낼 수 있고, 분개 2건이 기록된다")
    void transferMoney() throws Exception {
        User from = user("김한치", 50_000);
        User to = user("홍길동", 0);
        String body = send(from, from.accountNo(), to.accountNo(), 50_000L)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.balanceAfter").value(0))
                .andReturn().getResponse().getContentAsString();

        assertThat(entries(JsonPath.read(body, "$.txNo"))).containsExactly(
                "USER DEBIT 50000 0", "USER CREDIT 50000 50000");
        assertThat(balance(to)).isEqualTo(50_000);
        assertLedgerConsistent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "2000001", "null", "1.5", "99999999999999999999"})
    @DisplayName("잘못된 금액은 거절하고 잔액을 바꾸지 않는다")
    void invalidAmount(String amount) throws Exception {
        User from = user("김한치", 3_000_000);
        User to = user("홍길동", 0);
        postAs(from, "/api/v1/transfers", """
                {"fromAccountNo": "%s", "toAccountNo": "%s", "amount": %s}"""
                .formatted(from.accountNo(), to.accountNo(), amount))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        assertThat(balance(from)).isEqualTo(3_000_000);
    }

    @Test
    @DisplayName("보낼 수 없는 송금은 이유를 알려주고 아무것도 남기지 않는다")
    void rejected() throws Exception {
        User from = user("김한치", 49_999);
        User to = user("홍길동", 0);
        expectCode(send(from, from.accountNo(), from.accountNo(), 1L), 400, "SAME_ACCOUNT");
        expectCode(send(from, to.accountNo(), from.accountNo(), 1L), 404, "ACCOUNT_NOT_FOUND");
        expectCode(send(from, from.accountNo(), "999999999999", 1L), 404, "ACCOUNT_NOT_FOUND");
        expectCode(send(from, from.accountNo(), "000000000002", 1L), 404, "ACCOUNT_NOT_FOUND");
        expectCode(send(from, from.accountNo(), to.accountNo(), 50_000L), 409, "INSUFFICIENT_BALANCE");

        jdbc.sql("update account set status = 'FROZEN' where account_no = ?").param(to.accountNo()).update();
        expectCode(send(from, from.accountNo(), to.accountNo(), 1L), 409, "ACCOUNT_FROZEN");
        expectCode(postAs(to, "/api/v1/charges", new ChargeRequest(to.accountNo(), 1L)), 409, "ACCOUNT_FROZEN");

        assertThat(balance(from)).isEqualTo(49_999);
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("1일 한도까지만 보낼 수 있고, 한도를 바꾸면 바로 적용된다")
    void dailyLimit() throws Exception {
        User from = user("김한치", 4_000_000);
        User to = user("홍길동", 0);
        send(from, from.accountNo(), to.accountNo(), 2_000_000L).andExpect(status().isCreated());
        send(from, from.accountNo(), to.accountNo(), 1_000_000L).andExpect(status().isCreated());
        expectCode(send(from, from.accountNo(), to.accountNo(), 1L), 409, "DAILY_LIMIT_EXCEEDED");

        patchAs(from, "/api/v1/accounts/" + from.accountNo() + "/daily-limit",
                Map.of("dailyLimit", 3_000_001, "password", PASSWORD)).andExpect(status().isOk());
        send(from, from.accountNo(), to.accountNo(), 1L).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("거래 내역은 최신순으로 빠짐없이 이어진다")
    void entryPages() throws Exception {
        User from = user("김한치", 100_000);
        User to = user("홍길동", 0);
        for (long amount = 1; amount <= 4; amount++) {
            transfer(from, to, amount);
        }
        String path = "/api/v1/accounts/" + from.accountNo() + "/entries?size=2";
        String first = getAs(from, path)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries[0].amount").value(4))
                .andExpect(jsonPath("$.entries[0].fee").value(0))
                .andExpect(jsonPath("$.entries[0].side").value("DEBIT"))
                .andExpect(jsonPath("$.entries[0].counterpartyName").value("홍*동"))
                .andExpect(jsonPath("$.entries[0].reversed").value(false))
                .andExpect(jsonPath("$.entries[1].amount").value(3))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andReturn().getResponse().getContentAsString();
        String second = getAs(from, path + "&cursor=" + JsonPath.read(first, "$.nextCursor"))
                .andExpect(jsonPath("$.entries[0].amount").value(2))
                .andReturn().getResponse().getContentAsString();
        getAs(from, path + "&cursor=" + JsonPath.read(second, "$.nextCursor"))
                .andExpect(jsonPath("$.entries.length()").value(1))
                .andExpect(jsonPath("$.entries[0].txType").value("CHARGE"))
                .andExpect(jsonPath("$.entries[0].counterpartyName").value(nullValue()))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));

        getAs(to, "/api/v1/accounts/" + to.accountNo() + "/entries")
                .andExpect(jsonPath("$.entries[0].amount").value(4));
        getAs(from, "/api/v1/accounts/" + from.accountNo() + "/entries?size=51")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    @DisplayName("거래는 당사자만 볼 수 있고, 방향과 상대방은 보는 사람 기준이다")
    void getTransaction() throws Exception {
        User from = user("김한치", 100_000);
        User to = user("홍길동", 0);
        String txNo = transferService.transfer(from.id(), newKey(),
                new TransferRequest(from.accountNo(), to.accountNo(), 1_000L, "점심값")).response().txNo();

        getAs(from, "/api/v1/transactions/" + txNo)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.direction").value("OUT"))
                .andExpect(jsonPath("$.fee").value(0))
                .andExpect(jsonPath("$.counterpartyName").value("홍*동"))
                .andExpect(jsonPath("$.reversed").value(false));
        getAs(to, "/api/v1/transactions/" + txNo)
                .andExpect(jsonPath("$.direction").value("IN"))
                .andExpect(jsonPath("$.fee").value(0))
                .andExpect(jsonPath("$.counterpartyName").value("김*치"));
        expectCode(getAs(user("박문어", 0), "/api/v1/transactions/" + txNo), 404, "TRANSACTION_NOT_FOUND");
    }

    @Test
    @DisplayName("상대방이 이름을 바꿔도 지난 거래에는 거래 당시 이름이 나온다")
    void nameAtTransaction() throws Exception {
        User from = user("김한치", 10_000);
        User to = user("홍길동", 0);
        String before = JsonPath.read(send(from, from.accountNo(), to.accountNo(), 1L)
                .andReturn().getResponse().getContentAsString(), "$.txNo");
        rename(from, "박문어");
        rename(to, "이오징어");
        String after = JsonPath.read(send(from, from.accountNo(), to.accountNo(), 1L)
                .andReturn().getResponse().getContentAsString(), "$.txNo");

        getAs(from, "/api/v1/accounts/" + from.accountNo() + "/entries")
                .andExpect(jsonPath("$.entries[0].counterpartyName").value("이**어"))
                .andExpect(jsonPath("$.entries[1].counterpartyName").value("홍*동"));
        getAs(to, "/api/v1/accounts/" + to.accountNo() + "/entries")
                .andExpect(jsonPath("$.entries[0].counterpartyName").value("박*어"))
                .andExpect(jsonPath("$.entries[1].counterpartyName").value("김*치"));
        getAs(from, "/api/v1/transactions/" + before).andExpect(jsonPath("$.counterpartyName").value("홍*동"));
        getAs(to, "/api/v1/transactions/" + before).andExpect(jsonPath("$.counterpartyName").value("김*치"));
        getAs(from, "/api/v1/transactions/" + after).andExpect(jsonPath("$.counterpartyName").value("이**어"));
    }

    private void rename(User user, String name) throws Exception {
        patchAs(user, "/api/v1/members/me", Map.of("name", name)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("수수료가 있던 때의 송금은 낸 수수료가 보낸 사람에게만 보이고 원장도 맞는다")
    void oldTransferWithFee() throws Exception {
        User from = user("김한치", 100_000);
        User to = user("홍길동", 0);
        String txNo = transferService.transfer(from.id(), newKey(),
                new TransferRequest(from.accountNo(), to.accountNo(), 50_000L, null)).response().txNo();
        addOldFee(txNo, from);

        assertLedgerConsistent();
        getAs(from, "/api/v1/accounts/" + from.accountNo() + "/entries")
                .andExpect(jsonPath("$.entries[0].amount").value(50_500))
                .andExpect(jsonPath("$.entries[0].fee").value(500))
                .andExpect(jsonPath("$.entries[0].balanceAfter").value(49_500));
        getAs(to, "/api/v1/accounts/" + to.accountNo() + "/entries")
                .andExpect(jsonPath("$.entries[0].fee").value(0));
        getAs(from, "/api/v1/transactions/" + txNo).andExpect(jsonPath("$.fee").value(500));
        getAs(to, "/api/v1/transactions/" + txNo).andExpect(jsonPath("$.fee").value(0));
    }

    private ResultActions send(User user, String from, String to, Long amount) throws Exception {
        return postAs(user, "/api/v1/transfers", new TransferRequest(from, to, amount, null));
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
