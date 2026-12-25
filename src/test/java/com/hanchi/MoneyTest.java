package com.hanchi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.hanchi.account.AccountService;
import com.hanchi.auth.AuthService;
import com.hanchi.auth.LoginRequest;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.member.MemberService;
import com.hanchi.member.SignUpRequest;
import com.hanchi.transfer.ChargeRequest;
import com.hanchi.transfer.ChargeService;
import com.hanchi.transfer.TransferRequest;
import com.hanchi.transfer.TransferService;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** 계좌와 돈을 다루는 테스트의 공통 부모 */
public abstract class MoneyTest extends IntegrationTest {

    protected static final String PASSWORD = "passw0rd!";

    public static final String MISSING_NOTIFICATIONS = """
            select count(*) from ledger_transaction t
            join account f on f.id = t.from_account_id
            join account r on r.id = t.to_account_id and r.member_id <> f.member_id
            left join notification n on n.event_id = t.tx_no and n.member_id = r.member_id
                and n.type = 'TRANSFER_RECEIVED'
            where t.type = 'TRANSFER' and n.id is null""";

    @Autowired
    protected MemberService memberService;

    @Autowired
    protected AuthService authService;

    @Autowired
    protected AccountService accountService;

    @Autowired
    protected ChargeService chargeService;

    @Autowired
    protected TransferService transferService;

    @Autowired
    protected JsonMapper jsonMapper;

    public record User(Long id, String token, String accountNo) {
    }

    /** 계좌 하나를 가진 회원을 만들고 충전한다. */
    protected User user(String name, long balance) {
        String email = UUID.randomUUID() + "@example.com";
        Long id = memberService.signUp(new SignUpRequest(email, PASSWORD, name)).memberId();
        String token = authService.login(new LoginRequest(email, PASSWORD)).accessToken();
        User user = new User(id, token, accountService.open(id).accountNo());
        for (long left = balance; left > 0; left -= 1_000_000) {
            chargeService.charge(id, newKey(), new ChargeRequest(user.accountNo(), Math.min(left, 1_000_000)));
        }
        return user;
    }

    protected static String newKey() {
        return UUID.randomUUID().toString();
    }

    protected long balance(User user) {
        return accountService.get(user.id(), user.accountNo()).balance();
    }

    protected void transfer(User from, User to, long amount) {
        transferService.transfer(
                from.id(), newKey(), new TransferRequest(from.accountNo(), to.accountNo(), amount, null));
    }

    /** 방금 한 송금을, 수수료 500원을 함께 떼던 때 기록된 모양으로 바꾼다. */
    protected void addOldFee(String txNo, User from) {
        Long id = jdbc.sql("select id from ledger_transaction where tx_no = ?").param(txNo).query(Long.class).single();
        jdbc.sql("update ledger_transaction set fee = 500 where id = ?").param(id).update();
        jdbc.sql("""
                update ledger_entry set amount = amount + 500, balance_after = balance_after - 500
                where transaction_id = ? and side = 'DEBIT'""").param(id).update();
        jdbc.sql("update account set balance = balance - 500 where account_no = ?").param(from.accountNo()).update();
        jdbc.sql("""
                insert into ledger_entry (transaction_id, account_id, side, amount, business_date, created_at)
                select t.id, a.id, 'CREDIT', 500, t.business_date, t.created_at
                from ledger_transaction t join account a on a.type = 'SYSTEM_FEE' where t.id = ?""")
                .param(id).update();
    }

    protected ResultActions getAs(User user, String path) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + user.token()));
    }

    protected ResultActions postAs(User user, String path, Object body) throws Exception {
        return postAs(user, newKey(), path, body);
    }

    protected ResultActions postAs(User user, String idempotencyKey, String path, Object body) throws Exception {
        return send(post(path).header("Idempotency-Key", idempotencyKey), user, body);
    }

    protected ResultActions patchAs(User user, String path, Object body) throws Exception {
        return send(patch(path), user, body);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, User user, Object body) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + user.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body instanceof String json ? json : jsonMapper.writeValueAsString(body)));
    }

    /** 모든 작업을 동시에 시작하고 거절된 이유별 건수를 센다. 업무 오류가 아닌 예외는 그대로 던진다. */
    protected Map<ErrorCode, Integer> runConcurrently(List<Runnable> tasks) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ErrorCode>> results = new ArrayList<>();
        Map<ErrorCode, Integer> rejected = new EnumMap<>(ErrorCode.class);
        try (ExecutorService pool = Executors.newFixedThreadPool(32)) {
            for (Runnable task : tasks) {
                results.add(pool.submit(() -> {
                    start.await();
                    try {
                        task.run();
                        return null;
                    } catch (BusinessException e) {
                        return e.errorCode();
                    }
                }));
            }
            start.countDown();
            for (Future<ErrorCode> result : results) {
                if (result.get() != null) {
                    rejected.merge(result.get(), 1, Integer::sum);
                }
            }
        }
        return rejected;
    }

    /** 다른 회원에게 한 송금 중 받은 회원의 입금 알림이 없는 것의 수. 두 번 알리는 것은 유니크 제약이 막는다. */
    protected long transfersWithoutNotification() {
        return jdbc.sql(MISSING_NOTIFICATIONS).query(Long.class).single();
    }

    /** 서버가 켜진 뒤 InnoDB에서 일어난 데드락 수 */
    protected static long deadlocks() throws SQLException {
        try (Connection root = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword());
                ResultSet result = root.createStatement().executeQuery(
                        "select count from information_schema.innodb_metrics where name = 'lock_deadlocks'")) {
            result.next();
            return result.getLong(1);
        }
    }

    /** 기획서 4.5의 V1, V3, V4를 DB 전체에 대해 검사한다. */
    protected void assertLedgerConsistent() {
        assertThat(jdbc.sql("""
                select transaction_id from ledger_entry group by transaction_id
                having sum(if(side = 'DEBIT', amount, -amount)) <> 0""").query(Long.class).list())
                .as("V1 차변 합 = 대변 합").isEmpty();
        assertThat(jdbc.sql("""
                select a.id from account a where a.type = 'USER' and a.balance <> coalesce(
                    (select e.balance_after from ledger_entry e where e.account_id = a.id order by e.id desc limit 1),
                    0)""").query(Long.class).list())
                .as("V3 잔액 = 마지막 분개의 거래 후 잔액").isEmpty();
        assertThat(jdbc.sql("""
                select a.id from account a where a.type = 'USER' and a.balance <> coalesce(
                    (select sum(if(e.side = 'CREDIT', e.amount, -e.amount)) from ledger_entry e
                     where e.account_id = a.id), 0)""").query(Long.class).list())
                .as("잔액 = 분개 합계").isEmpty();
        long cash = sumOf("SYSTEM_CASH", "DEBIT");
        long fee = sumOf("SYSTEM_FEE", "CREDIT");
        long sales = sumOf("SYSTEM_SALES", "CREDIT");
        long balances = jdbc.sql("select coalesce(sum(balance), 0) from account where type = 'USER'")
                .query(Long.class).single();
        assertThat(cash).as("V4 현금 = 회원 잔액 합 + 예전 수수료 + 지급 전 결제 대금").isEqualTo(balances + fee + sales);
    }

    protected long sumOf(String accountType, String increasingSide) {
        return jdbc.sql("""
                select coalesce(sum(if(e.side = ?, e.amount, -e.amount)), 0)
                from ledger_entry e join account a on a.id = e.account_id where a.type = ?""")
                .param(increasingSide).param(accountType).query(Long.class).single();
    }
}
