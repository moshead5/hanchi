package com.hanchi.auth;

import java.util.Set;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * 비밀번호 없이 받는 체험 토큰의 권한. 회원의 권한(MemberRole)이 아니라 토큰에만 있으므로,
 * 같은 테스트 회원으로 비밀번호를 넣고 로그인하면 이 제한을 받지 않는다.
 */
public final class Trial {

    public static final String MEMBER = "TRIAL_MEMBER";
    public static final String ADMIN = "TRIAL_ADMIN";

    private static final Set<String> ROLES = Set.of(MEMBER, ADMIN);

    private Trial() {
    }

    public static boolean is(Jwt jwt) {
        return ROLES.contains(jwt.getClaimAsString("role"));
    }
}
