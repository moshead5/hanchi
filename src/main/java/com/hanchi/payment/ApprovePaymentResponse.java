package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;

public record ApprovePaymentResponse(
        @Schema(description = "APPROVED 승인, DECLINED 거절", example = "APPROVED")
        String outcome,

        @Schema(description = "결제의 거래번호. 환불할 때 쓴다. 거절했으면 null", example = "01KD5B3V7Q8M2N4P6R9S1T5W0X")
        String pgTxId,

        @Schema(description = "거절한 이유. 승인했으면 null", example = "INSUFFICIENT_BALANCE")
        String reason) {
}
