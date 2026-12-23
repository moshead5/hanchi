package com.hanchi.common.db;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param maxConcurrent 계좌 하나에 동시에 처리하는 요청 수. DB 연결 수보다 충분히 작아야 한다.
 * @param maxWaiting 그 뒤로 줄을 설 수 있는 요청 수. 넘으면 바로 거절한다.
 * @param maxWait 줄에서 기다리는 최대 시간
 */
@ConfigurationProperties("hanchi.account-gate")
public record AccountGateProperties(int maxConcurrent, int maxWaiting, Duration maxWait) {
}
