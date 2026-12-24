package com.hanchi.demo;

import com.hanchi.member.MemberRole;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record TrialRequest(
        @Schema(description = "USER는 회원 화면, ADMIN은 보기만 할 수 있는 관리자 화면", example = "USER")
        @NotNull(message = "둘러볼 화면을 골라 주세요.")
        MemberRole role) {
}
