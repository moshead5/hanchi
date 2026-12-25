package com.hanchi.payment;

import com.hanchi.account.Account;
import com.hanchi.account.AccountRepository;
import com.hanchi.account.AccountStatus;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.LockRetry;
import com.hanchi.ledger.Ledger;
import com.hanchi.ledger.LedgerTransaction;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * 정산이 끝난 날까지 모인 결제 대금을 가맹점의 계좌로 지급한다. 환불이 결제보다 많으면 지급하지 않고 다음 날 대금에서 뺀다.
 * 지급할 돈을 기록에서 매번 다시 계산하므로, 도중에 죽거나 여러 번 실행해도 한 번만 지급한다.
 */
@Service
public class PayoutService {

    private static final Logger log = LoggerFactory.getLogger(PayoutService.class);

    private final MerchantRepository merchantRepository;
    private final AccountRepository accountRepository;
    private final Ledger ledger;
    private final LockRetry lockRetry;
    private final JdbcClient jdbc;
    private final Clock clock;

    PayoutService(MerchantRepository merchantRepository, AccountRepository accountRepository, Ledger ledger,
            LockRetry lockRetry, JdbcClient jdbc, Clock clock) {
        this.merchantRepository = merchantRepository;
        this.accountRepository = accountRepository;
        this.ledger = ledger;
        this.lockRetry = lockRetry;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** @param date 정산을 마친 마지막 날. 그 뒤의 결제는 다음 정산까지 기다린다. */
    public void payAll(LocalDate date) {
        for (Merchant merchant : merchantRepository.findAll()) {
            try {
                long amount = lockRetry.execute(() -> pay(merchant, date));
                if (amount > 0) {
                    log.info("결제 대금을 지급했습니다. 가맹점={}, 기준일={}, 금액={}", merchant.getId(), date, amount);
                }
            } catch (RuntimeException e) {
                log.error("결제 대금을 지급하지 못했습니다. 다음 주기에 다시 시도합니다. 가맹점={}", merchant.getId(), e);
            }
        }
    }

    private long pay(Merchant merchant, LocalDate date) {
        Account account = accountRepository.findByIdForUpdate(merchant.getPayoutAccountId()).orElseThrow();
        // 지급할 돈은 계좌를 잠근 뒤에 계산해야 동시에 실행한 앞의 지급이 보인다.
        long amount = payable(merchant, date);
        if (amount <= 0) {
            return 0;
        }
        if (account.getStatus() != AccountStatus.ACTIVE) {
            log.warn("가맹점의 계좌가 정지돼 결제 대금을 지급하지 않습니다. 가맹점={}", merchant.getId());
            return 0;
        }
        LocalDateTime now = TimeConfig.now(clock);
        LedgerTransaction transaction =
                ledger.payout(merchant.getSalesAccountId(), merchant.getName(), account, amount, now);
        jdbc.sql("""
                insert into merchant_payout (merchant_id, business_date, transaction_id, amount, created_at)
                values (?, ?, ?, ?, ?)""")
                .params(merchant.getId(), date, transaction.getId(), amount, now).update();
        return amount;
    }

    /** 그날의 마감 잔액에서, 그 뒤에 이미 지급해 마감 잔액에 아직 반영되지 않은 돈을 뺀다. */
    private long payable(Merchant merchant, LocalDate date) {
        return jdbc.sql("""
                select coalesce((select closing from account_daily_balance
                                 where account_id = :sales and business_date = :date), 0)
                     - coalesce((select sum(p.amount) from merchant_payout p
                                 join ledger_transaction t on t.id = p.transaction_id
                                 where p.merchant_id = :merchant and t.business_date > :date), 0)""")
                .param("sales", merchant.getSalesAccountId()).param("date", date).param("merchant", merchant.getId())
                .query(Long.class).single();
    }
}
