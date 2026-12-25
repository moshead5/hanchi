package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

public record RefundPaymentRequest(
        @Schema(description = "환불할 결제의 주문번호", example = "20270110001")
        @NotNull(message = "주문번호를 입력해 주세요.")
        @Pattern(regexp = PaymentController.ID, message = "주문번호는 공백 없는 영문, 숫자, 기호 1~64자여야 합니다.")
        String orderId,

        @Schema(description = "승인할 때 받은 거래번호", example = "01KD5B3V7Q8M2N4P6R9S1T5W0X")
        String pgTxId,

        @Schema(description = "돌려줄 금액(원). 여러 번 나눠 돌려줄 수 있고, 합계는 결제 금액을 넘을 수 없다", example = "54400")
        @NotNull(message = "금액을 입력해 주세요.")
        @Positive(message = "금액은 1원 이상이어야 합니다.")
        Long amount,

        @Schema(description = "환불마다 다른 값. 같은 값으로 다시 보내면 한 번만 돌려준다", example = "cancel:1024")
        @NotNull(message = "환불 키를 입력해 주세요.")
        @Pattern(regexp = PaymentController.ID, message = "환불 키는 공백 없는 영문, 숫자, 기호 1~64자여야 합니다.")
        String refundKey) {
}
