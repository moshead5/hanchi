package com.hanchi.settlement;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record ResolveDiffResponse(
        @Schema(description = "안 맞는 기록 ID", example = "3")
        Long id,

        @Schema(description = "처리 시각", example = "2027-01-10T09:12:00+09:00")
        OffsetDateTime resolvedAt) {
}
