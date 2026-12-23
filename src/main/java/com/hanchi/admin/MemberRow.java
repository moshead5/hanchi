package com.hanchi.admin;

import com.hanchi.member.MemberRole;
import com.hanchi.member.MemberStatus;
import java.time.LocalDateTime;

record MemberRow(Long memberId, String email, String name, MemberRole role, MemberStatus status,
        long accountCount, long totalBalance, LocalDateTime createdAt) {
}
