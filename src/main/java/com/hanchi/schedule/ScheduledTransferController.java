package com.hanchi.schedule;

import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.SCHEDULE)
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RestController
@RequestMapping("/api/v1/scheduled-transfers")
public class ScheduledTransferController {

    private final ScheduledTransferService service;

    public ScheduledTransferController(ScheduledTransferService service) {
        this.service = service;
    }

    @Operation(summary = "예약 송금·자동이체 등록",
            description = "정한 시각에 한 번(ONCE) 또는 매달 같은 날(MONTHLY) 보낸다. 그날이 없는 달에는 말일에 보낸다. "
                    + "잔액과 1일 한도는 보내는 때에 확인하고, 모자라면 그날 자정 전까지 매시 정각에 다시 시도한다. "
                    + "계좌마다 20개까지 등록할 수 있다. 같은 키로 다시 요청하면 새로 등록하지 않고 최초 응답을 돌려준다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.IDEMPOTENCY_KEY_REQUIRED,
            ErrorCode.IDEMPOTENCY_KEY_REUSED, ErrorCode.MEMBER_LOCKED, ErrorCode.SAME_ACCOUNT,
            ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.ACCOUNT_FROZEN, ErrorCode.SCHEDULE_LIMIT_EXCEEDED,
            ErrorCode.TEMPORARILY_BUSY})
    @PostMapping
    @ApiResponse(responseCode = "201", description = "Created")
    public ResponseEntity<ScheduleTransferResponse> schedule(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "클라이언트가 만든 UUID. 최대 64자. 같은 요청을 다시 보낼 때는 같은 값을 쓴다",
                    required = true)
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ScheduleTransferRequest request) {
        return service.schedule(memberId(jwt), idempotencyKey, request).toResponseEntity();
    }

    @Operation(summary = "내 예약 송금·자동이체", description = "앞으로 보낼 예약과 최근 결과를 함께 준다. 취소한 예약은 나오지 않는다.")
    @GetMapping
    public ScheduleListResponse list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(memberId(jwt));
    }

    @Operation(summary = "예약 송금·자동이체 취소",
            description = "아직 보내지 않은 예약을 취소한다. 매달 보내는 자동이체는 다음 달부터 모두 멈춘다. "
                    + "이미 취소한 예약을 다시 취소해도 성공으로 응답한다.")
    @ApiErrors({ErrorCode.SCHEDULE_NOT_FOUND, ErrorCode.SCHEDULE_ENDED, ErrorCode.TEMPORARILY_BUSY})
    @DeleteMapping("/{scheduleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "예약 번호") @PathVariable Long scheduleId) {
        service.cancel(memberId(jwt), scheduleId);
    }

    private static Long memberId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
