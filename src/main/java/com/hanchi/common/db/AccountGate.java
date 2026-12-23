package com.hanchi.common.db;

import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * 계좌마다 동시에 처리하는 요청 수를 제한한다. DB 연결을 얻기 전에 불러야 한다.
 * 한 계좌로 몰린 요청은 어차피 행 락 앞에서 한 줄로 선다. DB 연결을 쥔 채로 줄을 서면 연결이 바닥나
 * 상관없는 계좌의 요청까지 멈추므로, 줄을 여기서 세운다. 돈의 정합성은 여전히 행 락이 지킨다.
 * 서버 한 대를 전제로 메모리에 센다. 서버를 늘리면 서버마다 따로 제한된다.
 */
@Component
public class AccountGate {

    private final AccountGateProperties properties;
    private final Map<String, Gate> gates = new ConcurrentHashMap<>();

    public AccountGate(AccountGateProperties properties) {
        this.properties = properties;
    }

    /** @throws BusinessException 줄이 꽉 찼거나 너무 오래 기다렸을 때. work는 시작하지 않은 상태다. */
    public <T> T execute(String accountNo, Supplier<T> work) {
        Gate gate = enter(accountNo);
        try {
            acquire(gate);
            try {
                return work.get();
            } finally {
                gate.permits.release();
            }
        } finally {
            leave(accountNo);
        }
    }

    /** 두 계좌를 함께 쓸 때. 반대 방향의 요청과 서로 기다리지 않도록 항상 작은 번호부터 들어간다. */
    public <T> T execute(String accountNo, String otherAccountNo, Supplier<T> work) {
        int order = accountNo.compareTo(otherAccountNo);
        if (order == 0) {
            return execute(accountNo, work);
        }
        String first = order < 0 ? accountNo : otherAccountNo;
        String second = order < 0 ? otherAccountNo : accountNo;
        return execute(first, () -> execute(second, work));
    }

    private Gate enter(String accountNo) {
        return gates.compute(accountNo, (key, existing) -> {
            Gate gate = existing == null ? new Gate(properties.maxConcurrent()) : existing;
            if (gate.users >= properties.maxConcurrent() + properties.maxWaiting()) {
                throw new BusinessException(ErrorCode.TEMPORARILY_BUSY);
            }
            gate.users++;
            return gate;
        });
    }

    /** 쓰는 요청이 없으면 지워서, 계좌 수만큼 메모리가 늘지 않게 한다. */
    private void leave(String accountNo) {
        gates.computeIfPresent(accountNo, (key, gate) -> --gate.users == 0 ? null : gate);
    }

    private void acquire(Gate gate) {
        try {
            if (!gate.permits.tryAcquire(properties.maxWait().toMillis(), TimeUnit.MILLISECONDS)) {
                throw new BusinessException(ErrorCode.TEMPORARILY_BUSY);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.TEMPORARILY_BUSY);
        }
    }

    int size() {
        return gates.size();
    }

    /** users는 ConcurrentHashMap의 compute 안에서만 읽고 바꾼다. */
    private static final class Gate {

        private final Semaphore permits;
        private int users;

        private Gate(int permits) {
            this.permits = new Semaphore(permits, true);
        }
    }
}
