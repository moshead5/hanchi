package com.hanchi.member;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/** 첫 관리자 계정 정보. 이메일을 비워 두면 만들지 않는다. */
@ConfigurationProperties("hanchi.admin")
public record AdminProperties(String email, String password) {

    public AdminProperties {
        if (StringUtils.hasText(email) && (password == null || !password.matches(SignUpRequest.PASSWORD_PATTERN))) {
            throw new IllegalArgumentException("ADMIN_PASSWORD는 영문과 숫자를 포함한 8~64자여야 합니다.");
        }
    }

    boolean isConfigured() {
        return StringUtils.hasText(email);
    }

    /** 비밀번호가 로그에 남지 않게 한다. */
    @Override
    public String toString() {
        return "AdminProperties[masked]";
    }
}
