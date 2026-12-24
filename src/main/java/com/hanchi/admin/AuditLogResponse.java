package com.hanchi.admin;

import com.hanchi.common.config.TimeConfig;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record AuditLogResponse(
        @Schema(description = "기록 ID", example = "31")
        Long logId,

        @Schema(description = "한 일", example = "MEMBER_LOCK")
        AuditAction action,

        @Schema(description = "실행한 관리자 ID", example = "1")
        Long adminId,

        @Schema(description = "실행한 관리자 이름", example = "관리자")
        String adminName,

        @Schema(description = "대상 회원 ID. 계좌를 바꿨으면 계좌 주인, 송금 취소면 돈을 받았던 회원, 정산 관련이면 null", example = "12")
        Long memberId,

        @Schema(description = "대상 회원 이름. 정산 관련이면 null", example = "김성원")
        String memberName,

        @Schema(description = "대상 계좌번호. 송금 취소면 돈을 받았던 계좌, 계좌와 상관없으면 null", example = "183920475612")
        String accountNo,

        @Schema(description = "취소한 송금의 거래번호. 송금 취소가 아니면 null", example = "01KD5B3V7Q8M2N4P6R9S1T5W0X")
        String txNo,

        @Schema(description = "사유. 정산 실행이면 정산 날짜", example = "비정상 송금 확인")
        String reason,

        @Schema(description = "실행 시각", example = "2027-01-10T12:30:01+09:00")
        OffsetDateTime createdAt) {

    /** 관리자가 직접 쓴 이유에는 다른 회원의 정보가 있을 수 있다. 서버가 쓴 이유만 보여준다. */
    AuditLogResponse forTrial() {
        boolean written = action != AuditAction.SETTLEMENT_RUN && action != AuditAction.TRANSFER_SIMULATION;
        return new AuditLogResponse(logId, action, adminId, "관리자", memberId, memberName, accountNo, txNo,
                written ? "이유는 체험에서 보이지 않습니다." : reason, createdAt);
    }

    static AuditLogResponse from(AuditLogRow row) {
        return new AuditLogResponse(row.logId(), row.action(), row.adminId(), row.adminName(), row.memberId(),
                row.memberName(), row.accountNo(), row.txNo(), row.reason(), TimeConfig.toOffset(row.createdAt()));
    }
}
