package com.hanchi.common.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * 키별로 첫 요청부터 window 동안 limit번까지 허용한다.
 * 서버 한 대를 전제로 메모리에 센다. 서버를 늘리면 공유 저장소로 옮겨야 하고, 서버를 다시 켜면 횟수가 초기화된다.
 */
public class RateLimiter {

    private static final long PURGE_INTERVAL_MILLIS = Duration.ofMinutes(1).toMillis();

    private final int limit;
    private final long windowMillis;
    private final Clock clock;
    private final Map<Object, Window> windows = new HashMap<>();
    private long nextPurgeAt;

    public RateLimiter(int limit, Duration window, Clock clock) {
        this.limit = limit;
        this.windowMillis = window.toMillis();
        this.clock = clock;
    }

    /**
     * 처리하기 전에 부른다. 처리한 뒤에 세면 동시에 들어온 요청이 모두 통과한다.
     *
     * @throws RateLimitExceededException 허용 횟수를 넘었을 때
     */
    public synchronized void acquire(Object key) {
        long now = clock.millis();
        purgeExpired(now);
        Window window = windows.get(key);
        if (window == null || window.endsAt <= now) {
            window = new Window(now + windowMillis);
            windows.put(key, window);
        }
        if (window.count >= limit) {
            throw new RateLimitExceededException(Duration.ofMillis(window.endsAt - now));
        }
        window.count++;
    }

    public synchronized void reset(Object key) {
        windows.remove(key);
    }

    /** 키를 바꿔 가며 요청해도 메모리가 계속 늘지 않게 끝난 기록을 지운다. */
    private void purgeExpired(long now) {
        if (now >= nextPurgeAt) {
            windows.values().removeIf(window -> window.endsAt <= now);
            nextPurgeAt = now + PURGE_INTERVAL_MILLIS;
        }
    }

    synchronized int size() {
        return windows.size();
    }

    private static final class Window {

        private final long endsAt;
        private int count;

        private Window(long endsAt) {
            this.endsAt = endsAt;
        }
    }
}
