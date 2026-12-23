package com.hanchi.transfer;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record TransferRequest(
        @Schema(description = "본인 계좌번호", example = "183920475612")
        @NotBlank(message = "보내는 계좌번호를 입력해 주세요.")
        String fromAccountNo,

        @Schema(description = "받는 계좌번호", example = "604817293350")
        @NotBlank(message = "받는 계좌번호를 입력해 주세요.")
        String toAccountNo,

        @Schema(description = "1~2,000,000원", example = "50000")
        @NotNull(message = "금액을 입력해 주세요.")
        @Positive(message = "금액은 1원 이상이어야 합니다.")
        Long amount,

        @Schema(description = "받는 분에게 표시할 메모. 최대 50자", example = "점심값")
        @Size(max = 50, message = "메모는 최대 50자입니다.")
        String memo) {
}
