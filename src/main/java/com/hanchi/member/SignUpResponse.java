package com.hanchi.member;

import io.swagger.v3.oas.annotations.media.Schema;

public record SignUpResponse(
        @Schema(description = "회원 ID", example = "12")
        Long memberId,

        @Schema(description = "이메일", example = "a@example.com")
        String email,

        @Schema(description = "이름", example = "김성원")
        String name) {

    static SignUpResponse from(Member member) {
        return new SignUpResponse(member.getId(), member.getEmail(), member.getName());
    }
}
