package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;

public record TrainResponse(
        @Schema(description = "기차표를 살 수 있으면 true", example = "true")
        boolean enabled) {
}
