package com.hanchi.common.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hanchi.IntegrationTest;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.CannotAcquireLockException;

class LockRetryTest extends IntegrationTest {

    @Autowired
    LockRetry lockRetry;

    @Test
    @DisplayName("락을 계속 얻지 못하면 3번 재시도한 뒤 503으로 거절한다")
    void giveUp() {
        AtomicInteger calls = new AtomicInteger();
        assertThatThrownBy(() -> lockRetry.execute(() -> {
            calls.incrementAndGet();
            throw new CannotAcquireLockException("deadlock");
        })).hasMessage(ErrorCode.TEMPORARILY_BUSY.message());
        assertThat(calls).hasValue(4);
    }

    @Test
    @DisplayName("잔액 부족 같은 업무 오류는 재시도하지 않는다")
    void doNotRetryBusinessError() {
        AtomicInteger calls = new AtomicInteger();
        assertThatThrownBy(() -> lockRetry.execute(() -> {
            calls.incrementAndGet();
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
        })).hasMessage(ErrorCode.INSUFFICIENT_BALANCE.message());
        assertThat(calls).hasValue(1);
    }
}
