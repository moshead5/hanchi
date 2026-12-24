package com.hanchi.schedule;

import com.hanchi.common.config.TimeConfig;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record ScheduleTransferResponse(
        @Schema(description = "예약 번호", example = "12")
        Long scheduleId,

        @Schema(description = "처음 보낼 시각", example = "2027-01-25T09:00:00+09:00")
        OffsetDateTime nextRunAt) {

    static ScheduleTransferResponse of(ScheduledTransfer schedule) {
        return new ScheduleTransferResponse(schedule.getId(), TimeConfig.toOffset(schedule.getNextRunAt()));
    }
}
