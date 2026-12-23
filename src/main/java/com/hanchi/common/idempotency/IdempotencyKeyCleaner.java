package com.hanchi.common.idempotency;

import com.hanchi.common.config.TimeConfig;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 7일이 지난 멱등키를 지운다. 이후 같은 키로 요청하면 새 요청으로 처리된다. */
@Component
class IdempotencyKeyCleaner {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyKeyCleaner.class);
    private static final Duration RETENTION = Duration.ofDays(7);
    private static final int BATCH_SIZE = 1_000;

    private final IdempotencyKeyRepository repository;
    private final Clock clock;

    IdempotencyKeyCleaner(IdempotencyKeyRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    void clean() {
        LocalDateTime before = TimeConfig.now(clock).minus(RETENTION);
        int total = 0;
        int deleted;
        do {
            deleted = repository.deleteOld(before, BATCH_SIZE);
            total += deleted;
        } while (deleted == BATCH_SIZE);
        log.info("지난 멱등키를 지웠습니다. 건수={}", total);
    }
}
