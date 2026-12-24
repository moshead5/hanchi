package com.hanchi.notification;

import io.swagger.v3.oas.annotations.media.Schema;

public record UnreadResponse(
        @Schema(description = "안 읽은 알림 수. 100이면 100개 이상이다", example = "3")
        int count,

        @Schema(description = "안 읽은 알림 중 가장 최근 것의 ID. 없으면 null", example = "3012")
        Long latestId) {
}
