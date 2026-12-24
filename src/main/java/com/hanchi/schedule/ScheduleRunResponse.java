package com.hanchi.schedule;

import com.hanchi.account.NameMasker;
import com.hanchi.common.config.TimeConfig;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record ScheduleRunResponse(
        @Schema(description = "결과 번호", example = "31")
        Long runId,

        @Schema(description = "보내는 계좌번호", example = "183920475612")
        String fromAccountNo,

        @Schema(description = "받는 계좌번호", example = "604817293350")
        String toAccountNo,

        @Schema(description = "가린 받는 사람 이름", example = "홍*동")
        String receiverName,

        @Schema(description = "금액", example = "50000")
        long amount,

        @Schema(description = "메모", example = "월세")
        String memo,

        @Schema(description = "ONCE는 한 번, MONTHLY는 매달 같은 날", example = "MONTHLY")
        RepeatType repeat,

        @Schema(description = "보내기로 한 시각", example = "2027-01-25T09:00:00+09:00")
        OffsetDateTime scheduledAt,

        @Schema(description = "실제로 보냈거나 실패로 끝난 시각", example = "2027-01-25T09:00:03+09:00")
        OffsetDateTime finishedAt,

        @Schema(description = "거래번호. 못 보냈으면 null", example = "01KDB3V8Q2W7X4YB5N6M7P8R9S")
        String txNo,

        @Schema(description = "못 보낸 이유. 보냈으면 null", example = "정지된 계좌입니다.")
        String failureReason) {

    static ScheduleRunResponse from(RunRow row) {
        return new ScheduleRunResponse(row.id(), row.fromAccountNo(), row.toAccountNo(),
                NameMasker.mask(row.receiverName()), row.amount(), row.memo(), row.repeatType(),
                TimeConfig.toOffset(row.scheduledAt()), TimeConfig.toOffset(row.finishedAt()),
                row.txNo(), row.failure() == null ? null : row.failure().message());
    }
}
