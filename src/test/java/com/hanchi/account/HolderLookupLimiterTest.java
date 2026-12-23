package com.hanchi.account;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hanchi.common.config.PolicyProperties;
import com.hanchi.common.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class HolderLookupLimiterTest {

    private Instant now = Instant.parse("2027-01-10T03:00:00Z");

    private final Clock clock = new Clock() {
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
    };

    @Test
    @DisplayName("회원별로 분당 횟수를 세고, 다음 분이 되면 다시 허용한다")
    void limit() {
        HolderLookupLimiter limiter = new HolderLookupLimiter(new PolicyProperties(0, 0, 0, 0, 0, 0, 2), clock);
        limiter.check(1L);
        limiter.check(1L);
        assertThatThrownBy(() -> limiter.check(1L)).hasMessage(ErrorCode.TOO_MANY_REQUESTS.message());
        assertThatCode(() -> limiter.check(2L)).doesNotThrowAnyException();

        now = now.plusSeconds(60);
        assertThatCode(() -> limiter.check(1L)).doesNotThrowAnyException();
    }
}
