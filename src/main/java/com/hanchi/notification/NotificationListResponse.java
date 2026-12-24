package com.hanchi.notification;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record NotificationListResponse(
        @Schema(description = "알림. 최신순")
        List<NotificationResponse> notifications,

        @Schema(description = "다음 요청에 넣을 cursor 값. 더 없으면 null", example = "3012")
        Long nextCursor,

        @Schema(description = "더 있는지 여부", example = "true")
        boolean hasNext) {
}
