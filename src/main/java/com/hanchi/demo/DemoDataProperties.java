package com.hanchi.demo;

import com.hanchi.member.SignUpRequest;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/** 테스트 회원 모두가 쓰는 비밀번호. 비워 두면 테스트 데이터를 만들지 않는다. */
@ConfigurationProperties("hanchi.demo")
public record DemoDataProperties(String password) {

    public DemoDataProperties {
        if (StringUtils.hasText(password) && !password.matches(SignUpRequest.PASSWORD_PATTERN)) {
            throw new IllegalArgumentException("DEMO_PASSWORD는 영문과 숫자를 포함한 8~64자여야 합니다.");
        }
    }

    boolean isConfigured() {
        return StringUtils.hasText(password);
    }

    /** 비밀번호가 로그에 남지 않게 한다. */
    @Override
    public String toString() {
        return "DemoDataProperties[masked]";
    }
}
