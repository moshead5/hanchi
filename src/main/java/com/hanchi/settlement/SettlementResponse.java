package com.hanchi.settlement;

import com.hanchi.common.config.TimeConfig;
import com.hanchi.settlement.SettlementRepository.SettlementRow;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.OffsetDateTime;

public record SettlementResponse(
        @Schema(description = "정산 날짜", example = "2027-01-09")
        LocalDate businessDate,

        @Schema(description = "RUNNING 진행 중, COMPLETED 완료, MISMATCH 돈이 맞지 않음, FAILED 도중에 멈춤",
                example = "COMPLETED")
        SettlementStatus status,

        @Schema(description = "충전 총액(원). 끝나기 전에는 합계가 모두 0", example = "13602000")
        long chargeAmount,

        @Schema(description = "송금 건수", example = "1204")
        int transferCount,

        @Schema(description = "송금 총액(원)", example = "48210000")
        long transferAmount,

        @Schema(description = "취소 총액(원)", example = "0")
        long reversalAmount,

        @Schema(description = "카드 결제 총액(원)", example = "1088000")
        long paymentAmount,

        @Schema(description = "카드 결제 환불 총액(원)", example = "54400")
        long refundAmount,

        @Schema(description = "가맹점에 지급한 결제 대금 총액(원)", example = "1033600")
        long payoutAmount,

        @Schema(description = "수수료(원). 수수료를 없애기 전 날짜만 0보다 크다", example = "0")
        long feeAmount,

        @Schema(description = "보낸 쪽 합계(원). 충전은 시스템이 보낸 쪽", example = "61812000")
        long debitTotal,

        @Schema(description = "받은 쪽 합계(원)", example = "61812000")
        long creditTotal,

        @Schema(description = "아직 처리하지 않은 안 맞는 기록 수", example = "0")
        int diffCount,

        @Schema(description = "시작 시각", example = "2027-01-10T00:30:00+09:00")
        OffsetDateTime startedAt,

        @Schema(description = "종료 시각. 진행 중이면 null", example = "2027-01-10T00:30:02+09:00")
        OffsetDateTime finishedAt) {

    static SettlementResponse from(SettlementRow row) {
        return new SettlementResponse(row.businessDate(), row.status(), row.chargeAmount(), row.transferCount(),
                row.transferAmount(), row.reversalAmount(), row.paymentAmount(), row.refundAmount(), row.payoutAmount(), row.feeAmount(), row.debitTotal(), row.creditTotal(),
                row.diffCount(), TimeConfig.toOffset(row.startedAt()),
                row.finishedAt() == null ? null : TimeConfig.toOffset(row.finishedAt()));
    }
}
