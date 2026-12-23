package com.hanchi.settlement;

import com.hanchi.admin.AuditAction;
import com.hanchi.admin.AuditRecorder;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SettlementService {

    private static final int MAX_DAYS = 92;

    private final SettlementRepository repository;
    private final AuditRecorder auditRecorder;
    private final Clock clock;

    SettlementService(SettlementRepository repository, AuditRecorder auditRecorder, Clock clock) {
        this.repository = repository;
        this.auditRecorder = auditRecorder;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SettlementListResponse list(LocalDate from, LocalDate to) {
        if (from.isAfter(to) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST,
                    "기간은 시작일부터 종료일까지 최대 %d일입니다.".formatted(MAX_DAYS));
        }
        return new SettlementListResponse(repository.findResults(from, to));
    }

    @Transactional(readOnly = true)
    public SettlementDetailResponse get(LocalDate date) {
        SettlementResponse result = repository.findResult(date)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        return SettlementDetailResponse.of(result, repository.findClosingTotals(date),
                repository.findDiffs(date).stream().map(DiffResponse::from).toList());
    }

    /** 원인과 조치만 남긴다. 잔액은 바꾸지 않는다. */
    @Transactional
    public ResolveDiffResponse resolve(Long adminId, Long diffId, String resolution) {
        LocalDateTime now = TimeConfig.now(clock);
        if (!repository.resolveDiff(diffId, resolution.strip(), now)) {
            throw new BusinessException(
                    repository.existsDiff(diffId) ? ErrorCode.DIFF_ALREADY_RESOLVED : ErrorCode.DIFF_NOT_FOUND);
        }
        auditRecorder.record(adminId, AuditAction.DIFF_RESOLVE, null, null, resolution);
        return new ResolveDiffResponse(diffId, TimeConfig.toOffset(now));
    }
}
