package com.hanchi.notification;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record MarkReadRequest(
        @ArraySchema(arraySchema = @Schema(description = "읽은 알림 ID. 한 번에 최대 100개"),
                schema = @Schema(example = "3012"))
        @NotEmpty(message = "읽은 알림을 하나 이상 보내 주세요.")
        @Size(max = 100, message = "한 번에 100개까지 읽음으로 바꿀 수 있습니다.")
        List<@NotNull Long> notificationIds) {
}
