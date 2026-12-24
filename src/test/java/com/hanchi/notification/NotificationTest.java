package com.hanchi.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.MoneyTest;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.member.ChangeMyInfoRequest;
import com.hanchi.transfer.ReversalService;
import com.hanchi.transfer.ReverseTransferRequest;
import com.hanchi.transfer.TransferRequest;
import com.jayway.jsonpath.JsonPath;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

class NotificationTest extends MoneyTest {

    private static final String PATH = "/api/v1/notifications";

    @Autowired
    Notifier notifier;

    @Autowired
    ReversalService reversalService;

    @Autowired
    TransactionTemplate transaction;

    @Test
    @DisplayName("돈을 받은 회원에게만 알림이 생기고, 보낸 사람 이름은 가린다")
    void received() throws Exception {
        User from = user("김한치", 100_000);
        User to = user("홍길동", 0);
        transfer(from, to, 50_000);

        getAs(to, PATH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notifications.length()").value(1))
                .andExpect(jsonPath("$.notifications[0].type").value("TRANSFER_RECEIVED"))
                .andExpect(jsonPath("$.notifications[0].title").value("입금"))
                .andExpect(jsonPath("$.notifications[0].body").value("김*치 님이 50,000원을 보냈습니다."))
                .andExpect(jsonPath("$.notifications[0].accountNo").value(to.accountNo()))
                .andExpect(jsonPath("$.notifications[0].read").value(false))
                .andExpect(jsonPath("$.notifications[0].createdAt").value(endsWith("+09:00")))
                .andExpect(jsonPath("$.hasNext").value(false));
        // 스스로 한 충전과 송금은 알리지 않는다.
        assertThat(bodies(from)).isEmpty();
        getAs(from, PATH + "/unread")
                .andExpect(jsonPath("$.count").value(0))
                .andExpect(jsonPath("$.latestId").value(nullValue()));
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("내 계좌끼리 옮긴 돈은 알리지 않는다")
    void ownAccounts() {
        User user = user("김한치", 10_000);
        String other = accountService.open(user.id()).accountNo();
        transferService.transfer(user.id(), newKey(), new TransferRequest(user.accountNo(), other, 1_000L, null));
        assertThat(bodies(user)).isEmpty();
    }

    @Test
    @DisplayName("거절된 송금은 알리지 않고, 같은 키로 다시 보낸 송금은 한 번만 알린다")
    void rejectedAndReplayed() {
        User from = user("김한치", 10_000);
        User to = user("홍길동", 0);
        assertThatThrownBy(() -> transfer(from, to, 10_001)).hasMessage(ErrorCode.INSUFFICIENT_BALANCE.message());
        assertThat(bodies(to)).isEmpty();

        String key = newKey();
        TransferRequest request = new TransferRequest(from.accountNo(), to.accountNo(), 10_000L, null);
        transferService.transfer(from.id(), key, request);
        transferService.transfer(from.id(), key, request);
        assertThat(bodies(to)).containsExactly("김*치 님이 10,000원을 보냈습니다.");
    }

    @Test
    @DisplayName("알림을 저장하지 못하면 송금도 취소되어, 알림 없이 돈만 움직이지 않는다")
    void transferRollsBackWithNotification() throws Exception {
        User from = user("김한치", 10_000);
        User to = user("홍길동", 0);
        asRoot("""
                create trigger fail_notification before insert on notification for each row
                if new.member_id = %d then signal sqlstate '45000' set message_text = '알림 저장 실패'; end if"""
                .formatted(to.id()));
        try {
            assertThatThrownBy(() -> transfer(from, to, 1_000)).isInstanceOf(DataAccessException.class);
        } finally {
            asRoot("drop trigger fail_notification");
        }
        assertThat(balance(from)).isEqualTo(10_000);
        assertThat(balance(to)).isZero();
        assertLedgerConsistent();

        transfer(from, to, 1_000);
        assertThat(bodies(to)).hasSize(1);
    }

    @Test
    @DisplayName("송금이 끝나기 직전에 취소되면 알림도 함께 사라지고, 트랜잭션 밖에서는 알림을 만들 수 없다")
    void notificationRollsBackWithWork() {
        User user = user("김한치", 0);
        transaction.executeWithoutResult(status -> {
            notify(user, "EVENT-1");
            status.setRollbackOnly();
        });
        assertThat(bodies(user)).isEmpty();
        assertThatThrownBy(() -> notify(user, "EVENT-1")).isInstanceOf(IllegalTransactionStateException.class);

        transaction.executeWithoutResult(status -> notify(user, "EVENT-1"));
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> notify(user, "EVENT-1")))
                .as("같은 일을 두 번 알리지 않는다").isInstanceOf(DataAccessException.class);
        assertThat(bodies(user)).hasSize(1);
    }

    @Test
    @DisplayName("송금을 취소하면 두 회원에게 모두 알리고, 예전 수수료까지 돌려받은 금액을 보여준다")
    void reversed() {
        User from = user("김한치", 100_000);
        User to = user("홍길동", 0);
        String txNo = transferService.transfer(from.id(), newKey(),
                new TransferRequest(from.accountNo(), to.accountNo(), 30_000L, null)).response().txNo();
        addOldFee(txNo, from);
        reversalService.reverse(from.id(), txNo, new ReverseTransferRequest("잘못 보냄"));

        assertThat(bodies(from)).containsExactly("홍*동 님에게 보낸 송금이 취소되어 30,500원을 돌려받았습니다.");
        assertThat(bodies(to)).containsExactly(
                "김*치 님이 보낸 송금이 취소되어 30,000원이 빠져나갔습니다.", "김*치 님이 30,000원을 보냈습니다.");
    }

    @Test
    @DisplayName("보낸 알림만 읽음이 되고, 다른 회원의 알림은 읽음으로 바꿀 수 없다")
    void markRead() throws Exception {
        User from = user("김한치", 100_000);
        User to = user("홍길동", 0);
        for (int amount = 1; amount <= 3; amount++) {
            transfer(from, to, amount);
        }
        String page = getAs(to, PATH + "?size=2")
                .andExpect(jsonPath("$.notifications.length()").value(2))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andReturn().getResponse().getContentAsString();
        List<Integer> shown = JsonPath.read(page, "$.notifications[*].notificationId");
        getAs(to, PATH + "/unread")
                .andExpect(jsonPath("$.count").value(3))
                .andExpect(jsonPath("$.latestId").value(shown.getFirst()));

        postAs(from, PATH + "/read", Map.of("notificationIds", shown)).andExpect(status().isNoContent());
        getAs(to, PATH + "/unread").andExpect(jsonPath("$.count").value(3));

        postAs(to, PATH + "/read", Map.of("notificationIds", shown)).andExpect(status().isNoContent());
        getAs(to, PATH + "/unread").andExpect(jsonPath("$.count").value(1));
        getAs(to, PATH).andExpect(jsonPath("$.notifications[0].read").value(true));
        getAs(to, PATH + "?cursor=" + shown.getLast())
                .andExpect(jsonPath("$.notifications.length()").value(1))
                .andExpect(jsonPath("$.notifications[0].read").value(false));

        for (Object invalid : List.of(List.of(), Collections.nCopies(101, 1), Collections.singletonList(null))) {
            postAs(to, PATH + "/read", Map.of("notificationIds", invalid)).andExpect(status().isBadRequest());
        }
    }

    @Test
    @DisplayName("송금과 읽음 처리와 이름 변경이 몰려도 데드락이 없고, 성공한 송금마다 알림이 정확히 하나씩 있다")
    void concurrent() throws Exception {
        User a = user("김한치", 1_000_000);
        User b = user("홍길동", 1_000_000);
        transfer(a, b, 1);
        transfer(b, a, 1);
        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            tasks.add(() -> transfer(a, b, 10));
            tasks.add(() -> transfer(b, a, 10));
            tasks.add(() -> transfer(a, b, 1_900_000)); // 잔액 부족
            tasks.add(() -> readAll(a));
            tasks.add(() -> memberService.changeMyInfo(b.id(), new ChangeMyInfoRequest("홍길동")));
        }
        long deadlocksBefore = deadlocks();
        assertThat(runConcurrently(tasks)).isEqualTo(Map.of(ErrorCode.INSUFFICIENT_BALANCE, 100));
        assertThat(deadlocks()).isEqualTo(deadlocksBefore);
        assertThat(bodies(a)).hasSize(101);
        assertThat(bodies(b)).hasSize(101);
        assertLedgerConsistent();
    }

    private void readAll(User user) {
        try {
            String page = getAs(user, PATH + "?size=50").andReturn().getResponse().getContentAsString();
            postAs(user, PATH + "/read", Map.of("notificationIds",
                    JsonPath.read(page, "$.notifications[*].notificationId"))).andExpect(status().isNoContent());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void notify(User user, String eventId) {
        notifier.send(user.id(), NotificationType.TRANSFER_RECEIVED, eventId, null, "내용", LocalDateTime.now());
    }

    private List<String> bodies(User user) {
        return jdbc.sql("select body from notification where member_id = ? order by id desc").param(user.id())
                .query(String.class).list();
    }

    private static void asRoot(String sql) throws Exception {
        try (Connection root = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword())) {
            root.createStatement().execute(sql);
        }
    }
}
