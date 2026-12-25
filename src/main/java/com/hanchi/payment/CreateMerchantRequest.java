package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateMerchantRequest(
        @Schema(description = "가맹점 이름. 회원의 거래 내역에 나온다. 최대 50자", example = "제자리")
        @NotBlank(message = "가맹점 이름을 입력해 주세요.")
        @Size(max = 50, message = "가맹점 이름은 최대 50자입니다.")
        String name,

        @Schema(description = "결제 대금을 지급받을 계좌번호 12자리", example = "110000000001")
        @NotNull(message = "계좌번호를 입력해 주세요.")
        String payoutAccountNo) {
}
