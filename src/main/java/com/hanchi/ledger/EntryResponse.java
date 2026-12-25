package com.hanchi.ledger;

import com.hanchi.account.NameMasker;
import com.hanchi.common.config.TimeConfig;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record EntryResponse(
        @Schema(description = "거래 내역 ID", example = "9012")
        Long entryId,

        @Schema(description = "거래번호", example = "01KD5B3V7Q8M2N4P6R9S1T5W0X")
        String txNo,

        @Schema(description = "거래 유형", example = "TRANSFER")
        TransactionType txType,

        @Schema(description = "DEBIT은 나간 돈, CREDIT은 들어온 돈", example = "DEBIT")
        EntrySide side,

        @Schema(description = "잔액이 바뀐 금액(원). 예전 송금은 수수료 포함", example = "50000")
        long amount,

        @Schema(description = "이 중 내가 낸 수수료(원). 송금 취소면 돌려받은 수수료. 수수료를 없애기 전의 송금만 0보다 크다", example = "0")
        long fee,

        @Schema(description = "거래 직후 잔액(원)", example = "150000")
        Long balanceAfter,

        @Schema(description = "메모. 없으면 null", example = "점심값")
        String memo,

        @Schema(description = "거래 당시 상대방 이름. 회원 이름은 가운데를 가리고 가맹점 이름은 그대로 준다. 충전은 null", example = "홍*동")
        String counterpartyName,

        @Schema(description = "취소된 거래인지 여부", example = "false")
        boolean reversed,

        @Schema(description = "거래 시각", example = "2027-01-10T12:30:01+09:00")
        OffsetDateTime createdAt) {

    static EntryResponse from(EntryRow row) {
        // 수수료는 보낸 사람만 냈다. 취소하면 그 사람에게 돈이 들어온다.
        EntrySide feeSide = row.txType() == TransactionType.REVERSAL ? EntrySide.CREDIT : EntrySide.DEBIT;
        return new EntryResponse(row.entryId(), row.txNo(), row.txType(), row.side(), row.amount(),
                row.side() == feeSide ? row.fee() : 0, row.balanceAfter(), row.memo(),
                row.txType().withMerchant()
                        ? row.counterpartyName() : NameMasker.mask(row.counterpartyName()), row.reversed(), TimeConfig.toOffset(row.createdAt()));
    }
}
