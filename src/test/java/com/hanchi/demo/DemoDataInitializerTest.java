package com.hanchi.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hanchi.MoneyTest;
import com.hanchi.account.AccountRepository;
import com.hanchi.auth.LoginRequest;
import com.hanchi.common.config.PolicyProperties;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.AccountGate;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.idempotency.IdempotencyService;
import com.hanchi.common.ratelimit.RateLimitProperties;
import com.hanchi.ledger.Ledger;
import com.hanchi.ledger.LedgerTransactionRepository;
import com.hanchi.member.MemberRepository;
import com.hanchi.settlement.SettlementRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;

class DemoDataInitializerTest extends MoneyTest {

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    LedgerTransactionRepository transactionRepository;

    @Autowired
    Ledger ledger;

    @Autowired
    IdempotencyService idempotency;

    @Autowired
    AccountGate accountGate;

    @Autowired
    LockRetry lockRetry;

    @Autowired
    PolicyProperties policy;

    @Autowired
    RateLimitProperties rateLimit;

    @Autowired
    SettlementRepository settlementRepository;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    Clock clock;

    @Test
    @DisplayName("비밀번호를 넣었을 때 한 번만 만들고, 원장과 잔액이 맞으며 미래 거래가 없다")
    void createOnce() {
        start("");
        assertThat(demoMembers()).isZero();

        start(PASSWORD);
        long transactions = transactionRepository.count();
        assertThat(demoMembers()).isEqualTo(DemoDataInitializer.NAMES.size());
        assertThat(authService.login(new LoginRequest(DemoDataInitializer.email(1), PASSWORD)).accessToken())
                .isNotBlank();
        assertLedgerConsistent();
        LocalDateTime latest = jdbc.sql("""
                select max(t.created_at) from ledger_transaction t join account a on a.id = t.to_account_id
                join member m on m.id = a.member_id where m.email like 'demo__@example.com'""")
                .query(LocalDateTime.class).single();
        assertThat(latest).isBefore(TimeConfig.now(clock));
        assertThat(jdbc.sql("""
                select count(*) from ledger_entry e join ledger_entry prev
                    on prev.account_id = e.account_id and prev.id < e.id and prev.created_at > e.created_at
                join account a on a.id = e.account_id join member m on m.id = a.member_id
                where m.email like 'demo__@example.com'""").query(Long.class).single())
                .as("원장 순서와 시각 순서가 다른 분개").isZero();
        assertThat(jdbc.sql("""
                select count(distinct t.business_date) from ledger_transaction t
                join account a on a.id = t.from_account_id join member m on m.id = a.member_id
                where m.email = ?""").param(DemoDataInitializer.email(1)).query(Long.class).single())
                .as("첫 회원이 송금한 날 수").isGreaterThan(20);

        start("another-passw0rd");
        assertThat(demoMembers()).isEqualTo(DemoDataInitializer.NAMES.size());
        assertThat(transactionRepository.count()).isEqualTo(transactions);
    }

    @Test
    @DisplayName("비밀번호가 규칙에 맞지 않으면 서버가 켜지지 않는다")
    void weakPassword() {
        assertThatThrownBy(() -> new DemoDataProperties("1234")).hasMessageContaining("DEMO_PASSWORD");
    }

    private long demoMembers() {
        return jdbc.sql("select count(*) from member where email like 'demo__@example.com'")
                .query(Long.class).single();
    }

    private void start(String password) {
        new DemoDataInitializer(new DemoDataProperties(password), memberRepository, passwordEncoder,
                accountRepository, transactionRepository, ledger, idempotency, accountGate, lockRetry, policy, rateLimit,
                settlementRepository, transactionManager, clock).run(null);
    }
}
