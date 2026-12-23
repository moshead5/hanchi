package com.hanchi.common.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AccountGateTest {

    @Test
    @DisplayName("한 계좌가 꽉 차면 그 계좌만 거절하고 다른 계좌는 바로 처리한다")
    void otherAccountsAreNotBlocked() throws Exception {
        AccountGate gate = new AccountGate(new AccountGateProperties(1, 0, Duration.ofSeconds(5)));
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(1)) {
            Future<String> hot = pool.submit(() -> gate.execute("A", "HOT", () -> {
                entered.countDown();
                await(finish);
                return "처리";
            }));
            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                assertBusy(gate, "B", "HOT");
                assertThat(gate.execute("B", "C", () -> "처리")).isEqualTo("처리");
            } finally {
                finish.countDown();
            }
            assertThat(hot.get()).isEqualTo("처리");
        }
        assertThat(gate.size()).isZero();
    }

    @Test
    @DisplayName("정한 시간 동안 차례가 오지 않으면 거절한다")
    void waitsOnlyUntilTimeout() throws Exception {
        AccountGate gate = new AccountGate(new AccountGateProperties(1, 1, Duration.ofMillis(50)));
        gate.execute("HOT", () -> {
            try (ExecutorService pool = Executors.newFixedThreadPool(1)) {
                pool.submit(() -> assertBusy(gate, "A", "HOT")).get();
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            return null;
        });
        assertThat(gate.size()).isZero();
    }

    @Test
    @DisplayName("서로 반대 방향으로 몰려도 멈추지 않고, 동시에 처리하는 수를 넘지 않는다")
    void oppositeDirections() throws Exception {
        AccountGate gate = new AccountGate(new AccountGateProperties(2, 1000, Duration.ofSeconds(10)));
        AtomicInteger running = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        List<Future<Integer>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(32)) {
            for (int i = 0; i < 1000; i++) {
                String from = i % 2 == 0 ? "A" : "B";
                String to = i % 2 == 0 ? "B" : "A";
                results.add(pool.submit(() -> gate.execute(from, to, () -> {
                    most.accumulateAndGet(running.incrementAndGet(), Math::max);
                    Thread.yield();
                    return running.decrementAndGet();
                })));
            }
            for (Future<Integer> result : results) {
                result.get(20, TimeUnit.SECONDS);
            }
        }
        assertThat(most.get()).isLessThanOrEqualTo(2);
        assertThat(gate.size()).isZero();
    }

    @Test
    @DisplayName("처리하다 실패해도 자리를 돌려준다")
    void releasesAfterFailure() {
        AccountGate gate = new AccountGate(new AccountGateProperties(1, 0, Duration.ofMillis(10)));
        assertThatThrownBy(() -> gate.execute("A", "B", () -> {
            throw new IllegalStateException();
        })).isInstanceOf(IllegalStateException.class);
        assertThat(gate.execute("A", "B", () -> "처리")).isEqualTo("처리");
        assertThat(gate.size()).isZero();
    }

    private static void assertBusy(AccountGate gate, String from, String to) {
        assertThatThrownBy(() -> gate.execute(from, to, () -> "처리"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.TEMPORARILY_BUSY));
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }
}
