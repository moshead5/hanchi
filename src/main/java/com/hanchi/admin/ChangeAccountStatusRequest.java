package com.hanchi.admin;

import com.hanchi.account.AccountStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ChangeAccountStatusRequest(
        @Schema(description = "FROZEN은 정지, ACTIVE는 정지 풀기", example = "FROZEN")
        @NotNull(message = "상태를 입력해 주세요.")
        AccountStatus status,

        @Schema(description = "관리 기록에 남길 사유. 최대 200자", example = "명의 도용 신고 접수")
        @NotBlank(message = "사유를 입력해 주세요.")
        @Size(max = 200, message = "사유는 최대 200자입니다.")
        String reason) {
}
