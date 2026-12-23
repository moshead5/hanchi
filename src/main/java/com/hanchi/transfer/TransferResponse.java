package com.hanchi.transfer;

import com.hanchi.common.config.TimeConfig;
import com.hanchi.ledger.LedgerTransaction;
import com.hanchi.ledger.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record TransferResponse(
        @Schema(description = "거래번호", example = "01KD5B3V7Q8M2N4P6R9S1T5W0X")
        String txNo,

        @Schema(description = "거래 유형", example = "TRANSFER")
        TransactionType type,

        @Schema(description = "보낸 금액(원)", example = "50000")
        long amount,

        @Schema(description = "수수료(원)", example = "500")
        long fee,

        @Schema(description = "송금 직후 내 잔액(원)", example = "150000")
        long balanceAfter,

        @Schema(description = "거래 시각", example = "2027-01-10T12:30:01+09:00")
        OffsetDateTime createdAt) {

    static TransferResponse of(LedgerTransaction transaction, long balanceAfter) {
        return new TransferResponse(transaction.getTxNo(), transaction.getType(), transaction.getAmount(),
                transaction.getFee(), balanceAfter, TimeConfig.toOffset(transaction.getCreatedAt()));
    }
}
