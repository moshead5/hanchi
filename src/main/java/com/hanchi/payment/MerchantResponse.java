package com.hanchi.payment;

import com.hanchi.common.config.TimeConfig;
import com.hanchi.payment.MerchantRepository.MerchantRow;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record MerchantResponse(
        @Schema(description = "가맹점 ID", example = "1")
        Long merchantId,

        @Schema(description = "가맹점 이름", example = "제자리")
        String name,

        @Schema(description = "결제 대금을 지급받을 계좌번호", example = "110000000001")
        String payoutAccountNo,

        @Schema(description = "등록 시각", example = "2027-01-10T12:30:01+09:00")
        OffsetDateTime createdAt) {

    static MerchantResponse from(MerchantRow row) {
        return new MerchantResponse(
                row.id(), row.name(), row.payoutAccountNo(), TimeConfig.toOffset(row.createdAt()));
    }
}
