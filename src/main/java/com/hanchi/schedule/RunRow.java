package com.hanchi.schedule;

import com.hanchi.common.error.ErrorCode;
import java.time.LocalDateTime;

record RunRow(Long id, String fromAccountNo, String toAccountNo, String receiverName, long amount, String memo,
        RepeatType repeatType, LocalDateTime scheduledAt, LocalDateTime finishedAt, String txNo, ErrorCode failure) {
}
