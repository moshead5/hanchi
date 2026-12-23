package com.hanchi.common.ratelimit;

import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.time.Duration;

public class RateLimitExceededException extends BusinessException {

    private static final int SECONDS_PER_MINUTE = 60;

    private final long retryAfterSeconds;

    RateLimitExceededException(Duration retryAfter) {
        this(Math.max(1, (retryAfter.toMillis() + 999) / 1_000));
    }

    private RateLimitExceededException(long retryAfterSeconds) {
        super(ErrorCode.TOO_MANY_REQUESTS, "요청이 너무 많습니다. %s 후 다시 시도해 주세요.".formatted(
                retryAfterSeconds < SECONDS_PER_MINUTE
                        ? retryAfterSeconds + "초"
                        : (retryAfterSeconds + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE + "분"));
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
