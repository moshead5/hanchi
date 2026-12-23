package com.hanchi.account;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record AccountListResponse(
        @Schema(description = "내 계좌. 먼저 만든 순서")
        List<AccountResponse> accounts) {
}
