package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

public record ApprovePaymentRequest(
        @Schema(description = "가맹점의 주문번호. 공백 없는 영문, 숫자, 기호 1~64자. 숫자로 보내도 된다", example = "20270110001")
        @NotNull(message = "주문번호를 입력해 주세요.")
        @Pattern(regexp = PaymentController.ID, message = "주문번호는 공백 없는 영문, 숫자, 기호 1~64자여야 합니다.")
        String orderId,

        @Schema(description = "결제 금액(원)", example = "54400")
        @NotNull(message = "금액을 입력해 주세요.")
        @Positive(message = "금액은 1원 이상이어야 합니다.")
        Long amount,

        @Schema(description = "체크카드 번호 16자리", example = "0000123456789012")
        @NotNull(message = "카드번호를 입력해 주세요.")
        String cardNumber) {

    /** 카드번호가 로그에 남지 않게 한다. */
    @Override
    public String toString() {
        return "ApprovePaymentRequest[orderId=%s, amount=%d]".formatted(orderId, amount);
    }
}
