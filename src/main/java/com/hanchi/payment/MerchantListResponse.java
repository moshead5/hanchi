package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record MerchantListResponse(
        @Schema(description = "먼저 등록한 순서의 가맹점 목록")
        List<MerchantResponse> merchants) {
}
