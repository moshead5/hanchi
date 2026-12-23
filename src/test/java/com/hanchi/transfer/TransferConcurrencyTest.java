package com.hanchi.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import com.hanchi.MoneyTest;
import com.hanchi.common.error.ErrorCode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class TransferConcurrencyTest extends MoneyTest {

    @Autowired
    TransactionTemplate transaction;

    @Test
    @DisplayName("서로에게 동시에 200건씩 보내도 모두 성공하고 1원도 틀리지 않는다")
    void oppositeDirections() throws Exception {
        User a = user("김한치", 1_000_000);
        User b = user("박문어", 1_000_000);
        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            tasks.add(() -> transfer(a, b, 1_000));
            tasks.add(() -> transfer(b, a, 1_000));
        }

        long deadlocksBefore = deadlocks();
        assertThat(runConcurrently(tasks)).isEmpty();
        assertThat(deadlocks()).isEqualTo(deadlocksBefore);
        assertThat(balance(a)).isEqualTo(1_000_000 - 200 * FEE);
        assertThat(balance(b)).isEqualTo(1_000_000 - 200 * FEE);
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("잔액이 10건분일 때 동시에 50건을 보내면 10건만 성공한다")
    void balanceNeverNegative() throws Exception {
        User from = user("김한치", 10 * (1_000 + FEE));
        User to = user("박문어", 0);

        assertThat(runConcurrently(Collections.nCopies(50, () -> transfer(from, to, 1_000))))
                .isEqualTo(Map.of(ErrorCode.INSUFFICIENT_BALANCE, 40));
        assertThat(balance(from)).isZero();
        assertThat(balance(to)).isEqualTo(10_000);
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("한도가 1건 남았을 때 동시에 50건을 보내면 1건만 성공한다")
    void limitNeverExceeded() throws Exception {
        User from = user("김한치", 1_000_000);
        User to = user("박문어", 0);
        jdbc.sql("update account set daily_limit = 1000 where account_no = ?").param(from.accountNo()).update();

        assertThat(runConcurrently(Collections.nCopies(50, () -> transfer(from, to, 1_000))))
                .isEqualTo(Map.of(ErrorCode.DAILY_LIMIT_EXCEEDED, 49));
        assertThat(balance(to)).isEqualTo(1_000);
        assertLedgerConsistent();
    }

    @Test
    @DisplayName("락 대기 시간을 넘겨도 다시 시도해 한 번만 송금한다")
    void retryAfterLockTimeout() throws Exception {
        User from = user("김한치", 10_000);
        User to = user("박문어", 0);
        CompletableFuture<Void> transfer = transaction.execute(status -> {
            jdbc.sql("select id from account where account_no = ? for update")
                    .param(from.accountNo()).query(Long.class).single();
            CompletableFuture<Void> waiting = CompletableFuture.runAsync(() -> transfer(from, to, 1_000));
            sleepMillis(3_500); // innodb_lock_wait_timeout은 3초
            assertThat(waiting).isNotDone();
            return waiting;
        });

        transfer.get(10, TimeUnit.SECONDS);
        assertThat(balance(to)).isEqualTo(1_000);
        assertLedgerConsistent();
    }

    private static void sleepMillis(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
