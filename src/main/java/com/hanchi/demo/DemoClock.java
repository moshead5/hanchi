package com.hanchi.demo;

import com.hanchi.common.config.TimeConfig;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** 지난 날짜의 거래를 만들 수 있도록 시각을 직접 옮기는 시계 */
class DemoClock extends Clock {

    private Instant now = Instant.EPOCH;

    void moveTo(LocalDateTime kst) {
        now = TimeConfig.toOffset(kst).toInstant();
    }

    @Override
    public Instant instant() {
        return now;
    }

    @Override
    public ZoneId getZone() {
        return TimeConfig.KST;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException();
    }
}
