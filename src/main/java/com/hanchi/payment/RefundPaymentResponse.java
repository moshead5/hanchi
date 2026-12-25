package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;

public record RefundPaymentResponse(
        @Schema(description = "돌려줬으면 true", example = "true")
        boolean done,

        @Schema(description = "환불의 거래번호. 돌려주지 않았으면 null", example = "01KD5B3V7Q8M2N4P6R9S1T5W0X")
        String refundTxId,

        @Schema(description = "돌려주지 않은 이유. 돌려줬으면 null", example = "REFUND_AMOUNT_EXCEEDED")
        String reason) {

    static RefundPaymentResponse rejected(String reason) {
        return new RefundPaymentResponse(false, null, reason);
    }
}
