package com.hanchi.transfer;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReverseTransferRequest(
        @Schema(description = "관리 기록에 남길 사유. 회원에게는 보이지 않는다. 최대 200자", example = "다른 사람에게 잘못 보냈다는 신고 확인")
        @NotBlank(message = "사유를 입력해 주세요.")
        @Size(max = 200, message = "사유는 최대 200자입니다.")
        String reason) {
}
