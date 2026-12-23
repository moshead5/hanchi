package com.hanchi.member;

import com.hanchi.common.config.TimeConfig;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record MyInfoResponse(
        @Schema(description = "회원 ID", example = "12")
        Long memberId,

        @Schema(description = "이메일", example = "a@example.com")
        String email,

        @Schema(description = "이름. 본인에게만 주므로 가리지 않음", example = "김성원")
        String name,

        @Schema(description = "USER는 일반 회원, ADMIN은 관리자", example = "USER")
        MemberRole role,

        @Schema(description = "가입 시각", example = "2027-01-10T12:00:00+09:00")
        OffsetDateTime createdAt) {

    static MyInfoResponse from(Member member) {
        return new MyInfoResponse(member.getId(), member.getEmail(), member.getName(), member.getRole(),
                TimeConfig.toOffset(member.getCreatedAt()));
    }
}
