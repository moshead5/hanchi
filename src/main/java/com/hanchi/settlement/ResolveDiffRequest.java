package com.hanchi.settlement;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResolveDiffRequest(
        @Schema(description = "원인과 조치 내용. 최대 200자", example = "DB에서 잔액을 직접 고친 것을 확인하고 원래 값으로 되돌림")
        @NotBlank(message = "조치 내용을 입력해 주세요.")
        @Size(max = 200, message = "조치 내용은 최대 200자입니다.")
        String resolution) {
}
