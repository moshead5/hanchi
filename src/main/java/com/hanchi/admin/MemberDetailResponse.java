package com.hanchi.admin;

import com.hanchi.account.Account;
import com.hanchi.account.AccountResponse;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.member.Member;
import com.hanchi.member.MemberRole;
import com.hanchi.member.MemberStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;

public record MemberDetailResponse(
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

        @Schema(description = "가입 시각", example = "2027-01-10T12:00:00+09:00")
        OffsetDateTime createdAt,

        @Schema(description = "회원의 계좌. 먼저 만든 순서")
        List<AccountResponse> accounts) {

    static MemberDetailResponse of(Member member, List<Account> accounts) {
        return new MemberDetailResponse(member.getId(), member.getEmail(), member.getName(), member.getRole(),
                member.getStatus(), TimeConfig.toOffset(member.getCreatedAt()),
                accounts.stream().map(AccountResponse::from).toList());
    }
}
