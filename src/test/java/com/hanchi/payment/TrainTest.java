package com.hanchi.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.MoneyTest;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class TrainTest extends MoneyTest {

    private static final String PREFIX = "https://jejari.test/hanchi#code=";

    @Autowired
    CardService cardService;

    @Autowired
    MerchantService merchantService;

    private User payer;
    private String apiKey;

    @BeforeEach
    void createMerchant() {
        payer = user("김한치", 0);
        apiKey = merchantService.create(payer.id(), new CreateMerchantRequest("제자리", payer.accountNo())).apiKey();
    }

    @Test
    @DisplayName("한치에서 받은 코드로 제자리가 회원과 카드를 알아내고, 같은 코드는 두 번 쓸 수 없다")
    void login() throws Exception {
        String code = code(payer);
        use(code, apiKey).andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").value(payer.id().toString()))
                .andExpect(jsonPath("$.name").value("김한치"))
                .andExpect(jsonPath("$.cardNo").value(cardService.get(payer.id(), payer.accountNo()).cardNo()))
                .andExpect(jsonPath("$.trial").value(false));
        use(code, apiKey).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LOGIN_CODE_INVALID"));
    }

    @Test
    @DisplayName("가맹점의 비밀 키가 없으면 코드가 있어도 회원 정보를 받을 수 없고, 코드도 그대로 남는다")
    void needsMerchantKey() throws Exception {
        String code = code(payer);
        use(code, "hk_wrong").andExpect(status().isUnauthorized());
        use(code, payer.token()).andExpect(status().isUnauthorized());
        use(code, apiKey).andExpect(status().isOk());
    }

    @Test
    @DisplayName("남의 계좌로는 갈 수 없고, 코드를 받은 뒤에 잠긴 회원도 들어갈 수 없다")
    void rejects() throws Exception {
        User other = user("이한치", 0);
        postAs(other, "/api/v1/accounts/" + payer.accountNo() + "/train-login", "").andExpect(status().isNotFound());

        String code = code(payer);
        jdbc.sql("update member set status = 'LOCKED' where id = ?").param(payer.id()).update();
        use(code, apiKey).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("코드는 1분이 지나면 쓸 수 없다")
    void expires() {
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2027-01-10T00:00:00Z"));
        LoginCodes codes = new LoginCodes(new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now.get();
            }
        });
        MerchantLoginResponse login = new MerchantLoginResponse("1", "김한치", "0000123456789012", false);
        String late = codes.create(login);
        String inTime = codes.create(login);
        now.updateAndGet(t -> t.plus(LoginCodes.TTL).minus(Duration.ofMillis(1)));
        assertThat(codes.use(inTime)).contains(login);
        now.updateAndGet(t -> t.plusMillis(1));
        assertThat(codes.use(late)).isEmpty();
    }

    private String code(User user) throws Exception {
        String url = JsonPath.read(postAs(user, "/api/v1/accounts/" + user.accountNo() + "/train-login", "")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.url");
        assertThat(url).startsWith(PREFIX);
        return url.substring(PREFIX.length());
    }

    private ResultActions use(String code, String key) throws Exception {
        return mvc.perform(post("/api/v1/merchant-logins").header("Authorization", "Bearer " + key)
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + code + "\"}"));
    }
}
