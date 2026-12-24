package com.hanchi.settlement;

import com.hanchi.auth.Trial;
import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 권한은 SecurityConfig가 /api/v1/admin 경로 전체에서 검사한다. */
@Tag(name = ApiTags.SETTLEMENT)
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RestController
@RequestMapping("/api/v1/admin")
public class SettlementController {

    private final SettlementRunner runner;
    private final SettlementService service;

    SettlementController(SettlementRunner runner, SettlementService service) {
        this.runner = runner;
        this.service = service;
    }

    @Operation(summary = "정산 수동 실행",
            description = "실행을 시작하고 끝나기 전에 바로 응답한다. FAILED는 멈춘 곳부터 이어서, MISMATCH는 처음부터 다시 검사한다. "
                    + "끝나면 밀린 다음 날짜도 이어서 정산한다. 정산은 매일 00:30에 자동으로 시작하므로 보통은 부를 일이 없다.")
    @ApiErrors({ErrorCode.INVALID_SETTLEMENT_DATE, ErrorCode.PREVIOUS_DAY_NOT_SETTLED,
            ErrorCode.SETTLEMENT_RUNNING, ErrorCode.SETTLEMENT_COMPLETED, ErrorCode.TEMPORARILY_BUSY})
    @PostMapping("/settlements/{date}/run")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RunSettlementResponse run(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "정산 날짜. 첫 거래가 있는 날부터 어제까지")
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        runner.request(adminId(jwt), date);
        return new RunSettlementResponse(date, SettlementStatus.RUNNING);
    }

    @Operation(summary = "정산 목록", description = "기간의 정산을 최신 날짜부터 조회한다. 기간은 최대 92일이다.")
    @ApiErrors(ErrorCode.INVALID_REQUEST)
    @GetMapping("/settlements")
    public SettlementListResponse list(
            @Parameter(description = "시작일") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(description = "종료일") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.list(from, to);
    }

    @Operation(summary = "정산 상세", description = "그날의 합계, 하루 끝 잔액, 안 맞는 기록 목록을 조회한다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.SETTLEMENT_NOT_FOUND})
    @GetMapping("/settlements/{date}")
    public SettlementDetailResponse get(@AuthenticationPrincipal Jwt jwt, @Parameter(description = "정산 날짜")
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        SettlementDetailResponse detail = service.get(date);
        return Trial.is(jwt) ? detail.forTrial() : detail;
    }

    @Operation(summary = "안 맞는 것 처리 기록",
            description = "원인과 처리 내용을 남긴다. 잔액은 바꾸지 않는다. 모두 처리한 뒤 그날 정산을 다시 실행해야 완료된다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.DIFF_NOT_FOUND, ErrorCode.DIFF_ALREADY_RESOLVED})
    @PatchMapping("/diffs/{id}")
    public ResolveDiffResponse resolve(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "안 맞는 기록 ID") @PathVariable Long id,
            @Valid @RequestBody ResolveDiffRequest request) {
        return service.resolve(adminId(jwt), id, request.resolution());
    }

    private static Long adminId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
