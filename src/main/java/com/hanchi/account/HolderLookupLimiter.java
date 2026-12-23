package com.hanchi.account;

import com.hanchi.common.config.PolicyProperties;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 계좌번호를 차례로 넣어 회원을 찾아내지 못하게 회원별 분당 조회 횟수를 제한한다.
 * 서버 한 대를 전제로 메모리에 센다. 서버를 늘리면 공유 저장소로 옮겨야 한다.
 */
@Component
class HolderLookupLimiter {

    private static final long MILLIS_PER_MINUTE = 60_000;

    private final int limit;
    private final Clock clock;
    private final Map<Long, Integer> counts = new HashMap<>();
    private long currentMinute;

    HolderLookupLimiter(PolicyProperties policy, Clock clock) {
        this.limit = policy.holderLookupsPerMinute();
        this.clock = clock;
    }

    synchronized void check(Long memberId) {
        long minute = clock.millis() / MILLIS_PER_MINUTE;
        if (minute != currentMinute) {
            counts.clear();
            currentMinute = minute;
        }
        if (counts.merge(memberId, 1, Integer::sum) > limit) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }
    }
}
