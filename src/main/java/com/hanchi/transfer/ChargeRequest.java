package com.hanchi.transfer;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ChargeRequest(
        @Schema(description = "본인 계좌번호", example = "183920475612")
        @NotBlank(message = "계좌번호를 입력해 주세요.")
        String accountNo,

        @Schema(description = "1~1,000,000원", example = "100000")
        @NotNull(message = "금액을 입력해 주세요.")
        @Positive(message = "금액은 1원 이상이어야 합니다.")
        Long amount) {
}
