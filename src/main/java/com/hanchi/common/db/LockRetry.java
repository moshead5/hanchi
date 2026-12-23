package com.hanchi.common.db;

import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 작업을 트랜잭션으로 실행하고, 데드락이나 락 대기 초과가 나면 새 트랜잭션에서 다시 실행한다.
 * 실패한 트랜잭션 안에서는 재시도할 수 없으므로 이미 열린 트랜잭션에서 호출하면 안 된다.
 */
@Component
public class LockRetry {

    private static final Logger log = LoggerFactory.getLogger(LockRetry.class);
    private static final int MAX_RETRIES = 3;
    private static final int MAX_BACKOFF_MILLIS = 50;

    private final TransactionTemplate transaction;

    public LockRetry(PlatformTransactionManager transactionManager) {
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public <T> T execute(Supplier<T> work) {
        for (int retry = 0; ; retry++) {
            try {
                return transaction.execute(status -> work.get());
            } catch (PessimisticLockingFailureException e) {
                if (retry == MAX_RETRIES) {
                    log.warn("락을 얻지 못해 요청을 거절합니다. 재시도={}", retry, e);
                    throw new BusinessException(ErrorCode.TEMPORARILY_BUSY);
                }
                log.info("락 획득 실패로 다시 시도합니다. 재시도={}", retry + 1);
                backoff();
            }
        }
    }

    private static void backoff() {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextInt(1, MAX_BACKOFF_MILLIS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.TEMPORARILY_BUSY);
        }
    }
}
