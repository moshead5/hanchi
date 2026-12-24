package com.hanchi.monitoring;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;

/** 네 목록의 i번째 값은 모두 from에서 stepSeconds를 i번 더한 시각의 값이다. */
public record ServerHistoryResponse(
        @Schema(description = "첫 값의 시각", example = "2027-01-10T08:00:00+09:00")
        OffsetDateTime from,

        @Schema(description = "값 사이의 간격(초)", example = "30")
        long stepSeconds,

        @Schema(description = "1분당 요청 수. 서버 상태 API의 요청은 세지 않는다. 앱이나 모니터링이 꺼져 있던 때는 null")
        List<Double> requestsPerMinute,

        @Schema(description = "요청의 95%가 끝난 시간(밀리초). 요청이 없던 때는 null")
        List<Double> responseTimeMs,

        @Schema(description = "서버 전체의 CPU 사용률(%). 기록이 없는 때는 null")
        List<Double> cpuPercent,

        @Schema(description = "서버 전체의 메모리 사용률(%). 기록이 없는 때는 null")
        List<Double> memoryPercent) {
}
