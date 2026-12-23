package com.hanchi.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record MemberListResponse(
        @Schema(description = "회원. 최근 가입한 순서")
        List<MemberSummaryResponse> members,

        @Schema(description = "다음 요청에 넣을 cursor 값. 더 없으면 null", example = "12")
        Long nextCursor,

        @Schema(description = "더 있는지 여부", example = "true")
        boolean hasNext) {
}
