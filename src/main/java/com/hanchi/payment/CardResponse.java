package com.hanchi.payment;

import com.hanchi.common.config.TimeConfig;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record CardResponse(
        @Schema(description = "카드번호 16자리", example = "0000123456789012")
        String cardNo,

        @Schema(description = "ACTIVE 사용 중, FROZEN 정지", example = "ACTIVE")
        CardStatus status,

        @Schema(description = "이 번호를 발급한 시각", example = "2027-01-10T12:30:01+09:00")
        OffsetDateTime issuedAt) {

    static CardResponse from(PaymentCard card) {
        return new CardResponse(card.getCardNo(), card.getStatus(), TimeConfig.toOffset(card.getCreatedAt()));
    }
}
