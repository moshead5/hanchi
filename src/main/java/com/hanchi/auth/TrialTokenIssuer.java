package com.hanchi.auth;

import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * 체험 토큰을 발급한다. 여러 사람이 한 회원을 함께 쓰므로 Refresh Token은 주지 않는다.
 * 주면 누군가 폐기된 토큰을 다시 보냈을 때 다른 사람의 체험까지 함께 끝난다.
 */
@Component
public class TrialTokenIssuer {

    private final AccessTokenIssuer accessTokenIssuer;
    private final Duration ttl;

    TrialTokenIssuer(AccessTokenIssuer accessTokenIssuer, JwtProperties properties) {
        this.accessTokenIssuer = accessTokenIssuer;
        this.ttl = properties.trialTokenTtl();
    }

    public String issue(Long memberId, boolean admin) {
        return accessTokenIssuer.issue(memberId, admin ? Trial.ADMIN : Trial.MEMBER, ttl);
    }

    public Duration ttl() {
        return ttl;
    }
}
