package com.hanchi.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import com.hanchi.MoneyTest;
import com.hanchi.common.error.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** 기획서 7장의 10,000건 시나리오. 오래 걸려서 평소 테스트에서는 빼고 gradlew loadTest로 실행한다. */
@Tag("load")
class TransferLoadTest extends MoneyTest {

    private static final int ACCOUNTS = 20;
    private static final int TRANSFERS = 10_000;

    @Test
    @DisplayName("계좌 20개 사이에서 10,000건을 동시에 보내도 1원도 틀리지 않는다")
    void randomTransfers() throws Exception {
        List<User> users = new ArrayList<>();
        for (int i = 0; i < ACCOUNTS; i++) {
            users.add(user("회원" + i, 1_000_000));
        }
        List<Runnable> tasks = new ArrayList<>();
        for (int i = 0; i < TRANSFERS; i++) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            User from = users.get(random.nextInt(ACCOUNTS));
            User to = users.get((users.indexOf(from) + random.nextInt(1, ACCOUNTS)) % ACCOUNTS);
            long amount = random.nextLong(1, 5_001);
            tasks.add(() -> transfer(from, to, amount));
        }

        long deadlocksBefore = deadlocks();
        long start = System.nanoTime();
        Map<ErrorCode, Integer> rejected = runConcurrently(tasks);
        double seconds = (System.nanoTime() - start) / 1e9;
        long deadlocks = deadlocks() - deadlocksBefore;
        int rejectedCount = rejected.values().stream().mapToInt(Integer::intValue).sum();
        System.out.printf("transfers=%d ok=%d rejected=%s seconds=%.1f tps=%.1f deadlock=%d%n",
                TRANSFERS, TRANSFERS - rejectedCount, rejected, seconds, TRANSFERS / seconds, deadlocks);

        // 잔액 부족과 한도 초과는 정상적인 거절이다. 락을 얻지 못한 요청은 없어야 한다.
        assertThat(rejected).doesNotContainKey(ErrorCode.TEMPORARILY_BUSY);
        assertThat(deadlocks).isZero();
        assertThat(jdbc.sql("select count(*) from ledger_transaction where type = 'TRANSFER'")
                .query(Integer.class).single()).isEqualTo(TRANSFERS - rejectedCount);
        assertThat(jdbc.sql("select count(*) from account where balance < 0").query(Integer.class).single()).isZero();
        assertThat(transfersWithoutNotification()).isZero();
        assertThat(jdbc.sql("select count(*) from notification").query(Integer.class).single())
                .isEqualTo(TRANSFERS - rejectedCount);
        assertLedgerConsistent();
    }
}
