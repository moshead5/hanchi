package com.hanchi.schedule;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record ScheduleListResponse(
        @Schema(description = "앞으로 보낼 예약. 먼저 보낼 순서")
        List<ScheduleResponse> schedules,

        @Schema(description = "최근 결과 20건. 최신순")
        List<ScheduleRunResponse> runs) {
}
