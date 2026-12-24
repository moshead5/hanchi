package com.hanchi.notification;

import com.hanchi.common.config.TimeConfig;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record NotificationResponse(
        @Schema(description = "알림 ID", example = "3012")
        Long notificationId,

        @Schema(description = "알림 종류", example = "TRANSFER_RECEIVED")
        NotificationType type,

        @Schema(description = "제목", example = "입금")
        String title,

        @Schema(description = "내용. 상대방 이름은 가운데를 가린다", example = "홍*동 님이 50,000원을 보냈습니다.")
        String body,

        @Schema(description = "관련된 내 계좌번호. 없으면 null", example = "123456789012")
        String accountNo,

        @Schema(description = "읽었는지 여부", example = "false")
        boolean read,

        @Schema(description = "알림이 생긴 시각", example = "2027-01-10T12:30:01+09:00")
        OffsetDateTime createdAt) {

    static NotificationResponse from(NotificationRow row) {
        return new NotificationResponse(row.id(), row.type(), row.title(), row.body(), row.accountNo(),
                row.readAt() != null, TimeConfig.toOffset(row.createdAt()));
    }
}
