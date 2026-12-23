package com.hanchi.common.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 횟수를 셀 접속자 주소를 구한다. 프록시 뒤에서는 모든 요청이 프록시 주소로 보이므로 프록시가 넣어 준 헤더를 읽는다.
 * 헤더는 누구나 꾸며 보낼 수 있어, 설정한 헤더 하나만 믿는다. 앱에 프록시를 거치지 않고 닿을 수 있으면 설정하면 안 된다.
 */
@Component
public class ClientIpResolver {

    private static final Logger log = LoggerFactory.getLogger(ClientIpResolver.class);
    private static final Pattern IP_LITERAL = Pattern.compile("[0-9.]{7,15}|[0-9a-fA-F:.]*:[0-9a-fA-F:.]*");
    private static final List<String> PROXY_HEADERS = List.of("CF-Connecting-IP", "X-Forwarded-For", "X-Real-IP");
    private static final int IPV6_PREFIX_BYTES = 8;

    private final String header;
    private final AtomicBoolean warned = new AtomicBoolean();

    ClientIpResolver(RateLimitProperties properties) {
        this.header = properties.clientIpHeader();
    }

    public String resolve(HttpServletRequest request) {
        if (!StringUtils.hasText(header)) {
            warnIfBehindProxy(request);
            return normalize(request.getRemoteAddr());
        }
        String value = request.getHeader(header);
        if (value == null || !IP_LITERAL.matcher(value.trim()).matches()) {
            warnOnce("CLIENT_IP_HEADER로 설정한 헤더가 요청에 없거나 IP가 아닙니다. 프록시가 이 헤더를 넘겨주는지 확인하세요.");
            return normalize(request.getRemoteAddr());
        }
        return normalize(value.trim());
    }

    /** IPv6는 한 사람이 /64 대역을 통째로 받아 주소를 계속 바꿀 수 있으므로 앞 64비트로 묶는다. */
    private static String normalize(String ip) {
        try {
            InetAddress address = InetAddress.getByName(ip);
            if (address instanceof Inet6Address) {
                return HexFormat.of().formatHex(Arrays.copyOf(address.getAddress(), IPV6_PREFIX_BYTES)) + "/64";
            }
            return address.getHostAddress();
        } catch (UnknownHostException e) {
            return ip;
        }
    }

    private void warnIfBehindProxy(HttpServletRequest request) {
        if (PROXY_HEADERS.stream().anyMatch(name -> request.getHeader(name) != null)) {
            warnOnce("프록시를 거친 요청인데 CLIENT_IP_HEADER가 비어 있습니다.");
        }
    }

    private void warnOnce(String reason) {
        if (warned.compareAndSet(false, true)) {
            log.warn("{} 모든 접속자를 한 명으로 세어 로그인이 함께 막힐 수 있습니다.", reason);
        }
    }
}
