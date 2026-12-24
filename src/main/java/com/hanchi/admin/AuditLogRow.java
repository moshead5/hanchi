package com.hanchi.admin;

import java.time.LocalDateTime;

record AuditLogRow(Long logId, AuditAction action, Long adminId, String adminName, Long memberId, String memberName,
        String accountNo, String txNo, String reason, LocalDateTime createdAt) {
}
