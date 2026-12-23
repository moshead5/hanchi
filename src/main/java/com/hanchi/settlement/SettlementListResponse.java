package com.hanchi.settlement;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record SettlementListResponse(
        @Schema(description = "정산. 최신 날짜부터")
        List<SettlementResponse> settlements) {
}
