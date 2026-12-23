package com.hanchi.account;

import io.swagger.v3.oas.annotations.media.Schema;

public record HolderResponse(
        @Schema(description = "계좌번호 12자리", example = "183920475612")
        String accountNo,

        @Schema(description = "가린 계좌 주인 이름", example = "홍*동")
        String holderName) {
}
