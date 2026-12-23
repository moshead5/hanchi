package com.hanchi.admin;

import com.hanchi.common.config.TimeConfig;
import com.hanchi.member.MemberRole;
import com.hanchi.member.MemberStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record MemberSummaryResponse(
        @Schema(description = "회원 ID", example = "12")
        Long memberId,

        @Schema(description = "이메일", example = "a@example.com")
        String email,

        @Schema(description = "이름", example = "김성원")
        String name,

        @Schema(description = "USER는 일반 회원, ADMIN은 관리자", example = "USER")
        MemberRole role,

        @Schema(description = "ACTIVE는 정상, LOCKED는 잠김", example = "ACTIVE")
        MemberStatus status,

        @Schema(description = "계좌 수", example = "2")
        long accountCount,

        @Schema(description = "모든 계좌의 잔액 합계(원)", example = "350000")
        long totalBalance,

        @Schema(description = "가입 시각", example = "2027-01-10T12:00:00+09:00")
        OffsetDateTime createdAt) {

    static MemberSummaryResponse from(MemberRow row) {
        return new MemberSummaryResponse(row.memberId(), row.email(), row.name(), row.role(), row.status(),
                row.accountCount(), row.totalBalance(), TimeConfig.toOffset(row.createdAt()));
    }
}
