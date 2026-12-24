package com.hanchi.schedule;

import com.hanchi.account.NameMasker;
import com.hanchi.common.config.TimeConfig;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record ScheduleResponse(
        @Schema(description = "예약 번호", example = "12")
        Long scheduleId,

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

        @Schema(description = "처음 보내기로 한 시각. 매달 며칠에 보내는지 알 수 있다", example = "2027-01-25T09:00:00+09:00")
        OffsetDateTime firstRunAt,

        @Schema(description = "다음에 보낼 시각", example = "2027-02-25T09:00:00+09:00")
        OffsetDateTime nextRunAt,

        @Schema(description = "이번 회차를 못 보내 다시 시도할 시각. 기다리는 중이 아니면 null",
                example = "2027-02-25T10:00:00+09:00")
        OffsetDateTime retryAt,

        @Schema(description = "다시 시도하는 이유. 기다리는 중이 아니면 null", example = "잔액이 부족합니다.")
        String retryReason) {

    static ScheduleResponse from(ScheduleRow row) {
        boolean retrying = row.lastFailure() != null;
        return new ScheduleResponse(row.id(), row.fromAccountNo(), row.toAccountNo(),
                NameMasker.mask(row.receiverName()), row.amount(), row.memo(), row.repeatType(),
                TimeConfig.toOffset(row.firstRunAt()), TimeConfig.toOffset(row.nextRunAt()),
                retrying ? TimeConfig.toOffset(row.nextAttemptAt()) : null,
                retrying ? row.lastFailure().message() : null);
    }
}
