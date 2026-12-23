package com.hanchi.auth;

import com.hanchi.common.ratelimit.RateLimitProperties;
import com.hanchi.common.ratelimit.RateLimiter;
import com.hanchi.member.Member;
import java.time.Clock;
import org.springframework.stereotype.Component;

/**
 * 비밀번호 대입을 막는다. 실패 횟수는 이메일만이 아니라 접속자와 이메일을 묶어 센다.
 * 이메일만으로 막으면 남이 일부러 틀려서 다른 사람의 로그인을 막을 수 있다.
 */
@Component
class LoginRateLimit {

    private final RateLimiter perIp;
    private final RateLimiter failures;

    LoginRateLimit(RateLimitProperties properties, Clock clock) {
        this.perIp = new RateLimiter(properties.loginPerIp().limit(), properties.loginPerIp().window(), clock);
        this.failures = new RateLimiter(properties.loginFailure().limit(), properties.loginFailure().window(), clock);
    }

    void acquire(String clientIp, String email) {
        perIp.acquire(clientIp);
        failures.acquire(new Attempt(clientIp, Member.normalizeEmail(email)));
    }

    void succeeded(String clientIp, String email) {
        failures.reset(new Attempt(clientIp, Member.normalizeEmail(email)));
    }

    private record Attempt(String clientIp, String email) {
    }
}
