package com.hanchi.settlement;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record ResolveDiffResponse(
        @Schema(description = "불일치 ID", example = "3")
        Long id,

        @Schema(description = "조치 시각", example = "2027-01-10T09:12:00+09:00")
        OffsetDateTime resolvedAt) {
}
