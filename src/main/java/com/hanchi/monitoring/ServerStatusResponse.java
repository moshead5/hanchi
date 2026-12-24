package com.hanchi.monitoring;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record ServerStatusResponse(
        @Schema(description = "확인한 시각", example = "2027-01-10T09:00:00+09:00")
        OffsetDateTime checkedAt,

        @Schema(description = "앱 서버가 켜진 시각", example = "2027-01-08T21:12:30+09:00")
        OffsetDateTime startedAt,

        @Schema(description = "앱 서버가 DB에 연결되면 true", example = "true")
        boolean databaseUp,

        @Schema(description = "요청 처리 상태. 모니터링에서 값을 못 읽으면 null")
        Traffic traffic,

        @Schema(description = "서버 디스크. 모니터링에서 값을 못 읽으면 null")
        Disk disk) {

    @Schema(name = "ServerTraffic")
    public record Traffic(
            @Schema(description = "1분당 요청 수. 최근 5분 평균이며 이 API의 요청은 세지 않는다", example = "42.5")
            double requestsPerMinute,

            @Schema(description = "최근 5분 동안 요청의 95%가 끝난 시간(밀리초). 요청이 없으면 null", example = "38")
            Long responseTimeMs,

            @Schema(description = "최근 24시간 동안 난 서버 오류 수. 503은 뺀다", example = "0")
            long errors,

            @Schema(description = "최근 24시간 동안 요청이 몰리거나 DB에 연결하지 못해 503으로 거절한 수", example = "0")
            long rejected) {
    }

    @Schema(name = "ServerDisk")
    public record Disk(
            @Schema(description = "전체 크기(바이트)", example = "502468108288")
            long totalBytes,

            @Schema(description = "쓴 크기(바이트)", example = "150740432486")
            long usedBytes) {
    }
}
