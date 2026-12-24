package com.hanchi.schedule;

import com.hanchi.transfer.TransferRequest;
import java.time.LocalDateTime;

/** 보낼 때가 된 회차. 잠그지 않고 읽으므로, 처리할 때 아직 유효한지 다시 확인해야 한다. */
record DueTransfer(Long scheduleId, Long memberId, String fromAccountNo, String toAccountNo, long amount,
        String memo, LocalDateTime scheduledAt, LocalDateTime attemptAt) {

    TransferRequest toRequest() {
        return new TransferRequest(fromAccountNo, toAccountNo, amount, memo);
    }
}
