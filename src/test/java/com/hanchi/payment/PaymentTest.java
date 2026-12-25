package com.hanchi.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.MoneyTest;
import com.hanchi.auth.LoginRequest;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class PaymentTest extends MoneyTest {

    @Autowired
    CardService cardService;

    @Autowired
    MerchantService merchantService;

    @Autowired
    PaymentService paymentService;

    private User owner;
    private String apiKey;
    private MerchantPrincipal merchant;
    private long salesBefore;

    @BeforeEach
    void createMerchant() {
        owner = user("박사장", 0);
        apiKey = merchantService.create(owner.id(), new CreateMerchantRequest("제자리", owner.accountNo())).apiKey();
        merchant = merchantService.authenticate(apiKey).orElseThrow();
        salesBefore = sumOf("SYSTEM_SALES", "CREDIT");
    }

    @Test
    @DisplayName("제자리가 보내는 형식 그대로 결제, 조회, 일부 환불을 하고 거래 내역과 알림에 가맹점 이름이 남는다")
    void payAndRefund() throws Exception {
        User payer = user("김한치", 100_000);
        String card = cardOf(payer);

        // 제자리는 주문번호를 숫자로 보낸다.
        String body = approve("{\"orderId\": 9007199254740993, \"amount\": 54400, \"cardNumber\": \"%s\"}".formatted(card))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("APPROVED"))
                .andExpect(jsonPath("$.reason").isEmpty())
                .andReturn().getResponse().getContentAsString();
        String txNo = JsonPath.read(body, "$.pgTxId");
        assertThat(balance(payer)).isEqualTo(45_600);

        send(get("/api/v1/payments/9007199254740993"))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.pgTxId").value(txNo));
        send(post("/api/v1/payments/9007199254740993/block"), "{}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.blocked").value(false));
        send(post("/api/v1/refunds"), """
                {"orderId": 9007199254740993, "pgTxId": "%s", "amount": 4400, "refundKey": "cancel:1"}""".formatted(txNo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(true))
                .andExpect(jsonPath("$.refundTxId").isNotEmpty());

        assertThat(balance(payer)).isEqualTo(50_000);
        getAs(payer, "/api/v1/accounts/" + payer.accountNo() + "/entries")
                .andExpect(jsonPath("$.entries[0].txType").value("REFUND"))
                .andExpect(jsonPath("$.entries[0].counterpartyName").value("제자리"))
                .andExpect(jsonPath("$.entries[1].txType").value("PAYMENT"))
                .andExpect(jsonPath("$.entries[1].counterpartyName").value("제자리"));
        assertThat(jdbc.sql("select type from notification where member_id = ? order by id").param(payer.id())
                .query(String.class).list()).containsExactly("PAYMENT_APPROVED", "PAYMENT_REFUNDED");
        assertSales(50_000);
    }

    @Test
    @DisplayName("하루치 목록에는 그 가맹점의 결제와 환불만 처리한 순서대로 나온다")
    void records() throws Exception {
        String card = cardOf(user("김한치", 10_000));
        String first = pay("1", 3_000, card).pgTxId();
        pay("declined", 3_000_000, card);
        String refund = refund("1", first, 1_000, "cancel:1").refundTxId();
        String second = pay("2", 500, card).pgTxId();
        MerchantPrincipal other = merchantService.authenticate(merchantService
                .create(owner.id(), new CreateMerchantRequest("다른 가게", owner.accountNo())).apiKey()).orElseThrow();
        paymentService.approve(other, new ApprovePaymentRequest("1", 700L, card));

        String today = LocalDate.now(ZoneId.of("Asia/Seoul")).toString();
        send(get("/api/v1/payments?date=" + today)).andExpect(status().isOk())
                .andExpect(jsonPath("$.records[*].txId", contains(first, refund, second)))
                .andExpect(jsonPath("$.records[1].type").value("REFUND"))
                .andExpect(jsonPath("$.records[1].orderId").value("1"))
                .andExpect(jsonPath("$.records[1].refundKey").value("cancel:1"))
                .andExpect(jsonPath("$.records[1].amount").value(1_000))
                .andExpect(jsonPath("$.nextCursor").isEmpty());
        send(get("/api/v1/payments?date=2020-01-01")).andExpect(jsonPath("$.records", hasSize(0)));
        send(get("/api/v1/payments?date=abc")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("거절도 200으로 이유를 주고, 나중에 잔액이 생겨도 같은 주문은 처음 결과를 그대로 준다")
    void declineReasons() throws Exception {
        User payer = user("김한치", 1_000);
        String card = cardOf(payer);
        assertDeclined("1", 1_001, card, "INSUFFICIENT_BALANCE");
        assertDeclined("2", 2_000_001, card, "PAYMENT_LIMIT_EXCEEDED");
        for (String unknown : List.of("0000999999999999", "4242", "카드")) {
            assertDeclined("no-card-" + unknown.length(), 1, unknown, "CARD_NOT_FOUND");
        }
        setStatus(payer, CardStatus.FROZEN);
        assertDeclined("3", 1, card, "CARD_FROZEN");
        setStatus(payer, CardStatus.ACTIVE);
        updateAccount(payer, "status = 'FROZEN'");
        assertDeclined("4", 1, card, "ACCOUNT_FROZEN");
        updateAccount(payer, "status = 'ACTIVE', daily_limit = 999");
        assertDeclined("5", 1_000, card, "DAILY_LIMIT_EXCEEDED");
        jdbc.sql("update member set status = 'LOCKED' where id = ?").param(payer.id()).update();
        assertDeclined("6", 1, card, "MEMBER_LOCKED");
        jdbc.sql("update member set status = 'ACTIVE' where id = ?").param(payer.id()).update();

        updateAccount(payer, "daily_limit = 3000000");
        transfer(user("박문어", 10_000), payer, 10_000);
        assertDeclined("1", 1_001, card, "INSUFFICIENT_BALANCE");
        send(get("/api/v1/payments/1")).andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.reason").value("INSUFFICIENT_BALANCE"));
        assertThat(balance(payer)).isEqualTo(11_000);
        assertSales(0);
    }

    @Test
    @DisplayName("송금과 결제를 합쳐 하루 한도를 세고, 환불받아도 한도는 돌아오지 않는다")
    void sharedDailyLimit() {
        User payer = user("김한치", 10_000);
        updateAccount(payer, "daily_limit = 3000");
        transfer(payer, owner, 1_000);
        String card = cardOf(payer);
        ApprovePaymentResponse paid = pay("1", 2_000, card);
        assertThat(refund("1", paid.pgTxId(), 2_000, "r").done()).isTrue();
        assertThat(pay("2", 1, card).reason()).isEqualTo("DAILY_LIMIT_EXCEEDED");
        assertSales(0);
    }

    @Test
    @DisplayName("같은 주문번호로 금액이나 카드가 다른 결제를 보내면 처음 결제를 승인으로 돌려주지 않고 거절한다")
    void orderIdReused() {
        User payer = user("김한치", 10_000);
        String card = cardOf(payer);
        ApprovePaymentResponse first = pay("1", 1_000, card);
        assertThat(pay("1", 1_000, card)).isEqualTo(first);
        assertThat(pay("1", 2_000, card).reason()).isEqualTo("ORDER_ID_REUSED");
        assertThat(pay("1", 1_000, cardOf(user("박문어", 10_000))).reason()).isEqualTo("ORDER_ID_REUSED");
        assertThat(balance(payer)).isEqualTo(9_000);
        assertSales(1_000);
    }

    @Test
    @DisplayName("같은 주문을 동시에 30번 보내도 한 번만 빠져나가고 모두 같은 거래번호를 받는다")
    void sameOrderConcurrently() throws Exception {
        User payer = user("김한치", 100_000);
        String card = cardOf(payer);
        Set<ApprovePaymentResponse> results = ConcurrentHashMap.newKeySet();
        runConcurrently(Collections.nCopies(30, () -> results.add(pay("1", 1_000, card))));
        assertThat(results).hasSize(1);
        assertThat(balance(payer)).isEqualTo(99_000);
        assertSales(1_000);
    }

    @Test
    @DisplayName("승인과 막기가 동시에 와도 하나만 이기고, 막았다고 답한 주문에서는 돈이 나가지 않는다")
    void approveAndBlockConcurrently() throws Exception {
        List<String> cards = new ArrayList<>();
        List<User> payers = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            payers.add(user("김한치", 100_000));
            cards.add(cardOf(payers.get(i)));
        }
        Queue<String> approved = new ConcurrentLinkedQueue<>();
        Queue<String> blocked = new ConcurrentLinkedQueue<>();
        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            String orderId = "race-" + i;
            String card = cards.get(i % 5);
            tasks.add(() -> {
                if (pay(orderId, 100, card).pgTxId() != null) {
                    approved.add(orderId);
                }
            });
            tasks.add(() -> {
                if (paymentService.block(merchant, orderId).blocked()) {
                    blocked.add(orderId);
                }
            });
        }
        assertThat(runConcurrently(tasks)).isEmpty();
        assertThat(approved).doesNotContainAnyElementsOf(blocked);
        assertThat(approved.size() + blocked.size()).isEqualTo(200);
        assertThat(payers.stream().mapToLong(this::balance).sum()).isEqualTo(500_000 - 100L * approved.size());
        assertThat(pay("late", 100, cards.getFirst()).pgTxId()).isNotNull();
        assertSales(100L * (approved.size() + 1));
    }

    @Test
    @DisplayName("막은 주문은 늦게 도착해도 거절하고, 받은 적 없는 주문은 NOT_FOUND로 답한다")
    void block() throws Exception {
        User payer = user("김한치", 1_000);
        String card = cardOf(payer);
        send(get("/api/v1/payments/1")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NOT_FOUND"));
        for (int i = 0; i < 2; i++) {
            send(post("/api/v1/payments/1/block"), "{}").andExpect(jsonPath("$.blocked").value(true));
        }
        assertDeclined("1", 1_000, card, "BLOCKED");
        send(get("/api/v1/payments/1")).andExpect(jsonPath("$.status").value("FAILED"));
        assertThat(balance(payer)).isEqualTo(1_000);
    }

    @Test
    @DisplayName("잔액이 10건분일 때 다른 주문 50건을 동시에 결제하면 10건만 승인한다")
    void balanceNeverNegative() throws Exception {
        User payer = user("김한치", 10_000);
        String card = cardOf(payer);
        Queue<String> outcomes = new ConcurrentLinkedQueue<>();
        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            String orderId = "order-" + i;
            tasks.add(() -> outcomes.add(pay(orderId, 1_000, card).outcome()));
        }
        assertThat(runConcurrently(tasks)).isEmpty();
        assertThat(Collections.frequency(outcomes, "APPROVED")).isEqualTo(10);
        assertThat(balance(payer)).isZero();
        assertSales(10_000);
    }

    @Test
    @DisplayName("같은 키로 동시에 환불해도 한 번만, 다른 키로 나눠 환불해도 결제 금액까지만 돌려준다")
    void refundConcurrently() throws Exception {
        User payer = user("김한치", 10_000);
        String txNo = pay("1", 10_000, cardOf(payer)).pgTxId();
        Set<RefundPaymentResponse> same = ConcurrentHashMap.newKeySet();
        runConcurrently(Collections.nCopies(30, () -> same.add(refund("1", txNo, 1_000, "cancel:1"))));
        assertThat(same).hasSize(1);
        assertThat(balance(payer)).isEqualTo(1_000);

        Queue<RefundPaymentResponse> others = new ConcurrentLinkedQueue<>();
        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            String key = "split:" + i;
            tasks.add(() -> others.add(refund("1", txNo, 1_000, key)));
        }
        runConcurrently(tasks);
        assertThat(others).filteredOn(RefundPaymentResponse::done).hasSize(9);
        assertThat(others).filteredOn(result -> !result.done())
                .allMatch(result -> result.reason().equals("REFUND_AMOUNT_EXCEEDED"));
        assertThat(balance(payer)).isEqualTo(10_000);
        assertSales(0);
    }

    @Test
    @DisplayName("카드번호를 바꾸거나 계좌와 회원이 정지돼도 환불은 결제한 계좌로 돌아온다")
    void refundAfterFreeze() {
        User payer = user("김한치", 1_000);
        String oldCard = cardOf(payer);
        String txNo = pay("1", 1_000, oldCard).pgTxId();
        String newCard = cardService.reissue(payer.id(), payer.accountNo()).cardNo();
        assertThat(newCard).isNotEqualTo(oldCard);
        updateAccount(payer, "status = 'FROZEN'");
        jdbc.sql("update member set status = 'LOCKED' where id = ?").param(payer.id()).update();

        assertThat(refund("1", txNo, 1_000, "cancel:1").done()).isTrue();
        assertThat(balance(payer)).isEqualTo(1_000);
        assertThat(pay("2", 1, oldCard).reason()).isEqualTo("CARD_NOT_FOUND");
        assertSales(0);
    }

    @Test
    @DisplayName("다른 거래번호, 다른 가맹점, 내용이 다른 환불 키로는 돌려주지 않는다")
    void refundRejected() {
        User payer = user("김한치", 10_000);
        String card = cardOf(payer);
        String first = pay("1", 1_000, card).pgTxId();
        String second = pay("2", 1_000, card).pgTxId();
        assertThat(refund("1", second, 1_000, "a").reason()).isEqualTo("PAYMENT_NOT_FOUND");
        assertThat(refund("1", null, 1_000, "a").reason()).isEqualTo("PAYMENT_NOT_FOUND");
        assertThat(refund("3", first, 1_000, "a").reason()).isEqualTo("PAYMENT_NOT_FOUND");
        assertThat(refund("1", first, 1_001, "a").reason()).isEqualTo("REFUND_AMOUNT_EXCEEDED");
        assertThat(refund("1", first, 500, "a").done()).isTrue();
        assertThat(refund("1", first, 400, "a").reason()).isEqualTo("REFUND_KEY_REUSED");
        assertThat(refund("2", second, 500, "a").reason()).isEqualTo("REFUND_KEY_REUSED");

        MerchantPrincipal other = merchantService.authenticate(merchantService
                .create(owner.id(), new CreateMerchantRequest("다른 가게", owner.accountNo())).apiKey()).orElseThrow();
        assertThat(paymentService.refund(other, new RefundPaymentRequest("1", first, 100L, "b")).reason())
                .isEqualTo("PAYMENT_NOT_FOUND");
        assertThat(paymentService.get(other, "1").status()).isEqualTo("NOT_FOUND");
        assertThat(balance(payer)).isEqualTo(8_500);
    }

    @Test
    @DisplayName("비밀 키가 없거나 틀리거나 바뀌면 401이고, 회원 토큰으로는 결제 API를, 비밀 키로는 회원 API를 쓸 수 없다")
    void authentication() throws Exception {
        mvc.perform(get("/api/v1/payments/1")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MERCHANT_KEY_INVALID"));
        mvc.perform(get("/api/v1/payments/1").header("Authorization", "Bearer hk_wrong"))
                .andExpect(status().isUnauthorized());
        getAs(owner, "/api/v1/payments/1").andExpect(status().isUnauthorized());
        postAs(owner, "/api/v1/refunds", "{}").andExpect(status().isUnauthorized());
        send(get("/api/v1/accounts")).andExpect(status().isUnauthorized());

        String newKey = merchantService.reissueKey(owner.id(), merchant.id()).apiKey();
        send(get("/api/v1/payments/1")).andExpect(status().isUnauthorized());
        apiKey = newKey;
        send(get("/api/v1/payments/1")).andExpect(status().isOk());
        assertThat(jdbc.sql("select api_key_hash from merchant where id = ?").param(merchant.id())
                .query(String.class).single()).isNotEqualTo(newKey).hasSize(64);
    }

    @Test
    @DisplayName("형식이 잘못된 요청은 400이고 주문으로 저장하지 않는다")
    void invalidRequests() throws Exception {
        for (String body : List.of("{}", "{\"orderId\": \"1\", \"amount\": 0, \"cardNumber\": \"1\"}",
                "{\"orderId\": \"주문\", \"amount\": 1, \"cardNumber\": \"1\"}",
                "{\"orderId\": \"%s\", \"amount\": 1, \"cardNumber\": \"1\"}".formatted("1".repeat(65)))) {
            approve(body).andExpect(status().isBadRequest());
        }
        send(get("/api/v1/payments/{id}", "주문")).andExpect(status().isBadRequest());
        send(post("/api/v1/payments/{id}/block", "주문"), "{}").andExpect(status().isBadRequest());
        send(get("/api/v1/payments/1")).andExpect(jsonPath("$.status").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("카드는 계좌마다 한 장이고, 남의 계좌의 카드는 볼 수도 만들 수도 없다")
    void cardApi() throws Exception {
        User user = user("김한치", 0);
        User other = user("박문어", 0);
        String path = "/api/v1/accounts/" + user.accountNo() + "/card";
        getAs(user, path).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CARD_NOT_FOUND"));
        Set<String> cardNos = ConcurrentHashMap.newKeySet();
        assertThat(runConcurrently(Collections.nCopies(10, () -> cardNos.add(cardOf(user))))).isEmpty();
        assertThat(cardNos).hasSize(1).allMatch(cardNo -> cardNo.matches("0000\\d{12}"));

        postAs(user, path, "").andExpect(status().isOk()).andExpect(jsonPath("$.cardNo").value(cardNos.iterator().next()));
        patchAs(user, path + "/status", Map.of("status", "FROZEN")).andExpect(jsonPath("$.status").value("FROZEN"));
        patchAs(user, path + "/status", "{}").andExpect(status().isBadRequest());
        postAs(user, path + "/reissue", "").andExpect(jsonPath("$.status").value("ACTIVE"));
        getAs(other, path).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        postAs(other, path, "").andExpect(status().isNotFound());
        postAs(other, path + "/reissue", "").andExpect(status().isNotFound());
        patchAs(other, path + "/status", Map.of("status", "FROZEN")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("가맹점은 관리자만 등록하고 키를 바꾸며, 목록에는 키가 나오지 않고 감사 로그가 남는다")
    void merchantApi() throws Exception {
        Map<String, String> body = Map.of("name", " 새 가게 ", "payoutAccountNo", owner.accountNo());
        String path = "/api/v1/admin/merchants";
        postAs(owner, path, body).andExpect(status().isForbidden());
        jdbc.sql("update member set role = 'ADMIN' where id = ?").param(owner.id()).update();
        String email = jdbc.sql("select email from member where id = ?").param(owner.id()).query(String.class).single();
        User admin = new User(owner.id(), authService.login(new LoginRequest(email, PASSWORD)).accessToken(), null);

        String created = postAs(admin, path, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.apiKey").isNotEmpty()).andReturn().getResponse().getContentAsString();
        Integer id = JsonPath.read(created, "$.merchantId");
        postAs(admin, path + "/" + id + "/key", "").andExpect(status().isOk());
        postAs(admin, path + "/0/key", "").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MERCHANT_NOT_FOUND"));
        postAs(admin, path, Map.of("name", "가게", "payoutAccountNo", "000")).andExpect(status().isNotFound());
        getAs(admin, path).andExpect(status().isOk())
                .andExpect(jsonPath("$.merchants[?(@.merchantId == %d)].name".formatted(id)).value("새 가게"))
                .andExpect(jsonPath("$..apiKey", hasSize(0)));
        assertThat(jdbc.sql("select action from admin_audit_log where admin_id = ? and reason = '가맹점 새 가게' order by id")
                .param(admin.id()).query(String.class).list()).containsExactly("MERCHANT_CREATE", "MERCHANT_KEY_REISSUE");
    }

    private String cardOf(User user) {
        return cardService.issue(user.id(), user.accountNo()).cardNo();
    }

    private void setStatus(User user, CardStatus status) {
        cardService.changeStatus(user.id(), user.accountNo(), status);
    }

    private void updateAccount(User user, String set) {
        jdbc.sql("update account set " + set + " where account_no = ?").param(user.accountNo()).update();
    }

    private ApprovePaymentResponse pay(String orderId, long amount, String card) {
        return paymentService.approve(merchant, new ApprovePaymentRequest(orderId, amount, card));
    }

    private RefundPaymentResponse refund(String orderId, String txNo, long amount, String key) {
        return paymentService.refund(merchant, new RefundPaymentRequest(orderId, txNo, amount, key));
    }

    private void assertDeclined(String orderId, long amount, String card, String reason) throws Exception {
        approve(jsonMapper.writeValueAsString(Map.of("orderId", orderId, "amount", amount, "cardNumber", card)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("DECLINED"))
                .andExpect(jsonPath("$.pgTxId").isEmpty())
                .andExpect(jsonPath("$.reason").value(reason));
    }

    private void assertSales(long expected) {
        assertThat(sumOf("SYSTEM_SALES", "CREDIT") - salesBefore).as("보관 중인 결제 대금").isEqualTo(expected);
        assertLedgerConsistent();
    }

    private ResultActions approve(String body) throws Exception {
        return send(post("/api/v1/payments/approve"), body);
    }

    private ResultActions send(MockHttpServletRequestBuilder request)
            throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + apiKey));
    }

    private ResultActions send(MockHttpServletRequestBuilder request,
            String body) throws Exception {
        return send(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
