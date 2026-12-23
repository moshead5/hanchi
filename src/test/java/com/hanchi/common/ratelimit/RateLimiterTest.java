package com.hanchi.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RateLimiterTest {

    private Instant now = Instant.parse("2027-01-10T03:00:00Z");

    private final RateLimiter limiter = new RateLimiter(2, Duration.ofMinutes(15), new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    });

    @Test
    @DisplayName("키마다 따로 세고, 시간이 지나면 다시 허용한다")
    void window() {
        limiter.acquire("a");
        limiter.acquire("a");
        assertThatCode(() -> limiter.acquire("b")).doesNotThrowAnyException();

        now = now.plus(Duration.ofMinutes(14)).plusSeconds(30);
        assertThatThrownBy(() -> limiter.acquire("a"))
                .isInstanceOfSatisfying(RateLimitExceededException.class,
                        e -> assertThat(e.retryAfterSeconds()).isEqualTo(30))
                .hasMessageContaining("30초 후");

        now = now.plusSeconds(30);
        assertThatCode(() -> limiter.acquire("a")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("동시에 요청해도 허용 횟수를 넘지 않는다")
    void concurrent() {
        AtomicInteger passed = new AtomicInteger();
        try (ExecutorService pool = Executors.newFixedThreadPool(16)) {
            for (int i = 0; i < 200; i++) {
                pool.submit(() -> {
                    limiter.acquire("a");
                    passed.incrementAndGet();
                });
            }
        }
        assertThat(passed).hasValue(2);
    }

    @Test
    @DisplayName("끝난 기록은 지워서 메모리에 쌓이지 않는다")
    void purge() {
        for (int i = 0; i < 1_000; i++) {
            limiter.acquire(i);
        }
        now = now.plus(Duration.ofMinutes(16));
        limiter.acquire("a");
        assertThat(limiter.size()).isEqualTo(1);
    }
}
