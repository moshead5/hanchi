package com.hanchi.common.config;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 시각은 KST로 저장하고 기준일도 KST 자정으로 나눈다.
 * 서버 시간대에 기대지 않도록 현재 시각은 항상 이 Clock으로 구한다.
 */
@Configuration
@EnableScheduling
public class TimeConfig {

    public static final ZoneId KST = ZoneId.of("Asia/Seoul");

    /** DB의 DATETIME(6)과 같은 정밀도로 맞춰, 응답과 나중에 조회한 값이 달라지지 않게 한다. */
    public static LocalDateTime now(Clock clock) {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }

    /** 응답에 쓰는 +09:00 시각으로 바꾼다. */
    public static OffsetDateTime toOffset(LocalDateTime kst) {
        return kst.atZone(KST).toOffsetDateTime();
    }

    @Bean
    Clock clock() {
        return Clock.system(KST);
    }
}
