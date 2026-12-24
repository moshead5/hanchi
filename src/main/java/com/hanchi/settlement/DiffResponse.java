package com.hanchi.settlement;

import com.hanchi.common.config.TimeConfig;
import com.hanchi.settlement.SettlementRepository.DiffRow;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record DiffResponse(
        @Schema(description = "안 맞는 기록 ID", example = "3")
        Long id,

        @Schema(description = "V1 보낸 쪽과 받은 쪽 금액이 다름, V2 하루 끝 잔액이 다름, V3 거래 장부에 기록 없이 잔액이 바뀜, V4 전체 돈의 합이 다름",
                example = "V3")
        CheckType checkType,

        @Schema(description = "다른 계좌번호. V1과 V4는 null", example = "183920475612")
        String accountNo,

        @Schema(description = "다른 거래번호. V1만 있음", example = "01KD5B3V7Q8M2N4P6R9S1T5W0X")
        String txNo,

        @Schema(description = "거래 장부 기준 값(원)", example = "150000")
        long expected,

        @Schema(description = "실제 값(원)", example = "149999")
        long actual,

        @Schema(description = "처리 내용. 아직이면 null", example = "원래 값으로 되돌림")
        String resolution,

        @Schema(description = "처리 시각. 아직이면 null", example = "2027-01-10T09:12:00+09:00")
        OffsetDateTime resolvedAt) {

    /** 가입한 회원의 계좌일 수 있으므로 가운데를 가리고, 관리자가 직접 쓴 글은 보여주지 않는다. */
    DiffResponse forTrial() {
        String masked = accountNo == null ? null : accountNo.substring(0, 4) + "****" + accountNo.substring(8);
        return new DiffResponse(id, checkType, masked, txNo, expected, actual,
                resolution == null ? null : "처리 내용은 체험에서 보이지 않습니다.", resolvedAt);
    }

    static DiffResponse from(DiffRow row) {
        return new DiffResponse(row.id(), row.checkType(), row.accountNo(), row.txNo(), row.expected(), row.actual(),
                row.resolution(), row.resolvedAt() == null ? null : TimeConfig.toOffset(row.resolvedAt()));
    }
}
