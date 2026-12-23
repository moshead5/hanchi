package com.hanchi.settlement;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

public record RunSettlementResponse(
        @Schema(description = "정산 기준일", example = "2027-01-09")
        LocalDate businessDate,

        @Schema(description = "항상 RUNNING. 결과는 정산 상세로 확인한다", example = "RUNNING")
        SettlementStatus status) {
}
