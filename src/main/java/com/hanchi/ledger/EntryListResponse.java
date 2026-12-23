package com.hanchi.ledger;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record EntryListResponse(
        @Schema(description = "거래 내역. 최신순")
        List<EntryResponse> entries,

        @Schema(description = "다음 요청에 넣을 cursor 값. 더 없으면 null", example = "9012")
        Long nextCursor,

        @Schema(description = "더 있는지 여부", example = "true")
        boolean hasNext) {
}
