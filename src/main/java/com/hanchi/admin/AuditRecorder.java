package com.hanchi.admin;

import com.hanchi.common.config.TimeConfig;
import java.time.Clock;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 바꾼 일과 기록이 함께 저장되거나 함께 취소되도록, 바꾸는 쪽의 트랜잭션 안에서만 부를 수 있다. */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class AuditRecorder {

    private final AuditLogRepository repository;
    private final Clock clock;

    AuditRecorder(AuditLogRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** @param memberId 대상 회원. 없으면 null
     *  @param accountId 대상 계좌. 없으면 null */
    public void record(Long adminId, AuditAction action, Long memberId, Long accountId, String reason) {
        record(adminId, action, memberId, accountId, null, reason);
    }

    /** @param transactionId 대상 거래. 없으면 null */
    public void record(Long adminId, AuditAction action, Long memberId, Long accountId, Long transactionId,
            String reason) {
        repository.save(new AuditLog(
                adminId, action, memberId, accountId, transactionId, reason.strip(), TimeConfig.now(clock)));
    }
}
