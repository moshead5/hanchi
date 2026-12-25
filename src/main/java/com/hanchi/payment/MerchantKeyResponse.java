package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;

public record MerchantKeyResponse(
        @Schema(description = "가맹점 ID", example = "1")
        Long merchantId,

        @Schema(description = "가맹점 서버가 쓸 비밀 키. 지금만 볼 수 있다", example = "hk_3q2-7wAbCdEf")
        String apiKey) {
}
