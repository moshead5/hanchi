package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;

public record BlockPaymentResponse(
        @Schema(description = "앞으로도 이 주문으로 돈이 나가지 않으면 true. 이미 승인했으면 false", example = "true")
        boolean blocked) {
}
