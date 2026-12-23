package com.hanchi.transfer;

import com.hanchi.common.config.TimeConfig;
import com.hanchi.ledger.LedgerTransaction;
import com.hanchi.ledger.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record ChargeResponse(
        @Schema(description = "거래번호", example = "01KD5B3V7Q8M2N4P6R9S1T5W0X")
        String txNo,

        @Schema(description = "거래 유형", example = "CHARGE")
        TransactionType type,

        @Schema(description = "충전 금액(원)", example = "100000")
        long amount,

        @Schema(description = "충전 직후 잔액(원)", example = "200500")
        long balanceAfter,

        @Schema(description = "거래 시각", example = "2027-01-10T12:00:00+09:00")
        OffsetDateTime createdAt) {

    static ChargeResponse of(LedgerTransaction transaction, long balanceAfter) {
        return new ChargeResponse(transaction.getTxNo(), transaction.getType(), transaction.getAmount(),
                balanceAfter, TimeConfig.toOffset(transaction.getCreatedAt()));
    }
}
