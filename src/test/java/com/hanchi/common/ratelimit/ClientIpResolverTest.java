package com.hanchi.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpResolverTest {

    private static final String HEADER = "CF-Connecting-IP";

    @Test
    @DisplayName("설정한 헤더로 프록시 뒤의 접속자를 구분한다")
    void header() {
        assertThat(resolve(HEADER, "203.0.113.7")).isEqualTo("203.0.113.7");
    }

    @Test
    @DisplayName("헤더를 설정하지 않으면 꾸며 보낸 헤더를 믿지 않는다")
    void ignoreHeaderWhenNotConfigured() {
        assertThat(resolve("", "203.0.113.7")).isEqualTo("172.18.0.5");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "example.com", "203.0.113.7, 10.0.0.1", "abc"})
    @DisplayName("IP가 아닌 값이면 접속한 주소를 쓴다")
    void invalidValue(String value) {
        assertThat(resolve(HEADER, value)).isEqualTo("172.18.0.5");
    }

    @Test
    @DisplayName("IPv6는 같은 /64 대역이면 한 접속자로 본다")
    void ipv6() {
        assertThat(resolve(HEADER, "2001:db8:1:2::1"))
                .isEqualTo(resolve(HEADER, "2001:db8:1:2:ffff::9"))
                .isNotEqualTo(resolve(HEADER, "2001:db8:1:3::1"));
    }

    private static String resolve(String configuredHeader, String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.18.0.5");
        request.addHeader(HEADER, value);
        return new ClientIpResolver(new RateLimitProperties(configuredHeader, null, null, null, null)).resolve(request);
    }
}
