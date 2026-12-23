package com.hanchi.admin;

import com.hanchi.member.MemberStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ChangeMemberStatusRequest(
        @Schema(description = "LOCKED는 잠금, ACTIVE는 잠금 풀기", example = "LOCKED")
        @NotNull(message = "상태를 입력해 주세요.")
        MemberStatus status,

        @Schema(description = "관리 기록에 남길 사유. 최대 200자", example = "비정상 송금 확인")
        @NotBlank(message = "사유를 입력해 주세요.")
        @Size(max = 200, message = "사유는 최대 200자입니다.")
        String reason) {
}
