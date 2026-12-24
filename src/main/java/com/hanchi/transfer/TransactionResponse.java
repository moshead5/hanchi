package com.hanchi.transfer;

import com.hanchi.ledger.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record TransactionResponse(
        @Schema(description = "거래번호", example = "01KD5B3V7Q8M2N4P6R9S1T5W0X")
        String txNo,

        @Schema(description = "거래 유형", example = "TRANSFER")
        TransactionType type,

        @Schema(description = "거래 금액(원). 수수료 제외", example = "50000")
        long amount,

        @Schema(description = "내가 낸 수수료(원). 송금 취소면 돌려받은 수수료. 수수료를 없애기 전의 송금만 0보다 크다", example = "0")
        long fee,

        @Schema(description = "OUT은 보낸 거래, IN은 받은 거래. 내 계좌끼리 보내면 OUT", example = "OUT")
        TransferDirection direction,

        @Schema(description = "거래 당시 상대방 이름. 가운데를 가린다. 충전은 null", example = "홍*동")
        String counterpartyName,

        @Schema(description = "취소된 거래인지 여부", example = "false")
        boolean reversed,

        @Schema(description = "거래 시각", example = "2027-01-10T12:30:01+09:00")
        OffsetDateTime createdAt) {
}
