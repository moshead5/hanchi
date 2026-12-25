package com.hanchi.payment;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 한치에 로그인한 회원을 가맹점에도 로그인시키는 일회용 코드.
 * 서버 한 대를 전제로 메모리에 둔다. 서버를 다시 켜면 사라지지만, 1분짜리라 버튼을 한 번 더 누르면 된다.
 */
@Component
class LoginCodes {

    static final Duration TTL = Duration.ofMinutes(1);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final Clock clock;
    private final Map<String, Entry> entries = new HashMap<>();

    LoginCodes(Clock clock) {
        this.clock = clock;
    }

    synchronized String create(MerchantLoginResponse login) {
        long now = clock.millis();
        entries.values().removeIf(entry -> entry.expiresAt() <= now);
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String code = HexFormat.of().formatHex(bytes);
        entries.put(code, new Entry(login, now + TTL.toMillis()));
        return code;
    }

    /** 꺼내면서 지우므로, 같은 코드가 동시에 와도 한 번만 성공한다. */
    synchronized Optional<MerchantLoginResponse> use(String code) {
        return Optional.ofNullable(entries.remove(code))
                .filter(entry -> entry.expiresAt() > clock.millis())
                .map(Entry::login);
    }

    private record Entry(MerchantLoginResponse login, long expiresAt) {
    }
}
