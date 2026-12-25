package com.hanchi.settlement;

import com.hanchi.settlement.SettlementRepository.ClosingTotals;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record SettlementDetailResponse(
        @Schema(description = "정산 결과. 정산 목록의 항목과 같다")
        SettlementResponse settlement,

        @Schema(description = "하루 끝 잔액을 계산한 회원 계좌 수", example = "320")
        int accountCount,

        @Schema(description = "V4 왼쪽: 시스템 현금의 하루 끝 잔액(원)", example = "92100000")
        long cashBalance,

        @Schema(description = "V4 오른쪽: 회원들의 하루 끝 잔액 합계(원)", example = "91950000")
        long memberBalance,

        @Schema(description = "V4 오른쪽: 수수료 계좌의 하루 끝 잔액(원)", example = "150000")
        long feeBalance,

        @Schema(description = "V4 오른쪽: 가맹점에 아직 지급하지 않은 결제 대금(원). 지급한 뒤 환불하면 0보다 작을 수 있다", example = "0")
        long salesBalance,

        @Schema(description = "안 맞는 기록 목록. 처리한 것도 포함")
        List<DiffResponse> diffs) {

    SettlementDetailResponse forTrial() {
        return new SettlementDetailResponse(settlement, accountCount, cashBalance, memberBalance, feeBalance,
                salesBalance, diffs.stream().map(DiffResponse::forTrial).toList());
    }

    static SettlementDetailResponse of(
            SettlementResponse settlement, ClosingTotals totals, List<DiffResponse> diffs) {
        return new SettlementDetailResponse(settlement, totals.accountCount(), totals.cashBalance(),
                totals.memberBalance(), totals.feeBalance(), totals.salesBalance(), diffs);
    }
}
