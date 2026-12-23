package com.hanchi.admin;

import com.hanchi.account.AccountStatus;
import io.swagger.v3.oas.annotations.media.Schema;

public record AccountStatusResponse(
        @Schema(description = "계좌번호 12자리", example = "183920475612")
        String accountNo,

        @Schema(description = "바뀐 상태", example = "FROZEN")
        AccountStatus status) {
}
