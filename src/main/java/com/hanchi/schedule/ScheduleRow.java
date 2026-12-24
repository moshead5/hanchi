package com.hanchi.schedule;

import com.hanchi.common.error.ErrorCode;
import java.time.LocalDateTime;

record ScheduleRow(Long id, String fromAccountNo, String toAccountNo, String receiverName, long amount,
        String memo, RepeatType repeatType, LocalDateTime firstRunAt, LocalDateTime nextRunAt,
        LocalDateTime nextAttemptAt, ErrorCode lastFailure) {
}
