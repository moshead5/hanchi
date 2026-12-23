package com.hanchi.common.ratelimit;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("hanchi.rate-limit")
public record RateLimitProperties(
        String clientIpHeader, Rule loginPerIp, Rule loginFailure, Rule signUpPerIp, Rule passwordCheck) {

    public record Rule(int limit, Duration window) {
    }
}
