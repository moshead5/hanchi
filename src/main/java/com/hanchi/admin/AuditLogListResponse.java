package com.hanchi.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record AuditLogListResponse(
        @Schema(description = "감사 로그. 최신순")
        List<AuditLogResponse> logs,

        @Schema(description = "다음 요청에 넣을 커서. 더 없으면 null", example = "31")
        Long nextCursor,

        @Schema(description = "더 있는지 여부", example = "true")
        boolean hasNext) {
}
