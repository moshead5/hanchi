package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record ChangeCardStatusRequest(
        @Schema(description = "FROZEN은 정지, ACTIVE는 정지 풀기", example = "FROZEN")
        @NotNull(message = "상태를 입력해 주세요.")
        CardStatus status) {
}
