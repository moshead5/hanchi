package com.hanchi.common.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 시각은 KST로 저장하고 기준일도 KST 자정으로 나눈다.
 * 서버 시간대에 기대지 않도록 현재 시각은 항상 이 Clock으로 구한다.
 */
@Configuration
public class TimeConfig {

    public static final ZoneId KST = ZoneId.of("Asia/Seoul");

    @Bean
    Clock clock() {
        return Clock.system(KST);
    }
}
