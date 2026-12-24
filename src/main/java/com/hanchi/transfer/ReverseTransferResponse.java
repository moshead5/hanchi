package com.hanchi.transfer;

import com.hanchi.common.config.TimeConfig;
import com.hanchi.ledger.LedgerTransaction;
import com.hanchi.ledger.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record ReverseTransferResponse(
        @Schema(description = "새로 생긴 취소 거래의 거래번호", example = "01KD7C4W8R9N3P5Q7S0T2V6X1Y")
        String txNo,

        @Schema(description = "거래 유형", example = "REVERSAL")
        TransactionType type,

        @Schema(description = "취소한 송금의 거래번호", example = "01KD5B3V7Q8M2N4P6R9S1T5W0X")
        String originalTxNo,

        @Schema(description = "받은 사람에게서 돌려받은 금액(원)", example = "50000")
        long amount,

        @Schema(description = "보낸 사람에게 함께 돌려준 수수료(원). 수수료를 없애기 전의 송금만 0보다 크다", example = "0")
        long fee,

        @Schema(description = "취소 시각", example = "2027-01-10T12:40:00+09:00")
        OffsetDateTime createdAt) {

    static ReverseTransferResponse of(LedgerTransaction reversal, LedgerTransaction original) {
        return new ReverseTransferResponse(reversal.getTxNo(), reversal.getType(), original.getTxNo(),
                reversal.getAmount(), reversal.getFee(), TimeConfig.toOffset(reversal.getCreatedAt()));
    }
}
