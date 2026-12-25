package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;

public record PaymentResponse(
        @Schema(description = "APPROVED 승인, FAILED 거절했거나 막은 주문, NOT_FOUND 받은 적 없는 주문", example = "APPROVED")
        String status,

        @Schema(description = "결제의 거래번호. 승인하지 않았으면 null", example = "01KD5B3V7Q8M2N4P6R9S1T5W0X")
        String pgTxId,

        @Schema(description = "거절한 이유. 없으면 null", example = "INSUFFICIENT_BALANCE")
        String reason) {
}
