package com.hanchi.transfer;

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
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.TRANSFER)
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RestController
@RequestMapping("/api/v1")
public class TransferController {

    private final ChargeService chargeService;
    private final TransferService transferService;

    public TransferController(ChargeService chargeService, TransferService transferService) {
        this.chargeService = chargeService;
        this.transferService = transferService;
    }

    @Operation(summary = "충전", description = "가상 머니를 충전한다. 실제 결제 연동은 없다. "
                    + "같은 키로 다시 요청하면 새로 처리하지 않고 "
                    + "최초 응답과 Idempotency-Replayed: true 헤더를 돌려준다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.IDEMPOTENCY_KEY_REQUIRED,
            ErrorCode.IDEMPOTENCY_KEY_REUSED, ErrorCode.MEMBER_LOCKED, ErrorCode.ACCOUNT_NOT_FOUND,
            ErrorCode.ACCOUNT_FROZEN, ErrorCode.TEMPORARILY_BUSY})
    @PostMapping("/charges")
    @ApiResponse(responseCode = "201", description = "Created")
    public ResponseEntity<ChargeResponse> charge(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "클라이언트가 만든 UUID. 최대 64자. 같은 요청을 다시 보낼 때는 같은 값을 쓴다",
                    required = true)
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ChargeRequest request) {
        return chargeService.charge(memberId(jwt), idempotencyKey, request).toResponseEntity();
    }

    @Operation(summary = "송금",
            description = "건당 수수료 500원은 보내는 사람이 부담한다. 1일 한도에는 수수료를 뺀 송금액만 더한다. "
                    + "같은 키로 다시 요청하면 새로 처리하지 않고 "
                    + "최초 응답과 Idempotency-Replayed: true 헤더를 돌려준다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.IDEMPOTENCY_KEY_REQUIRED,
            ErrorCode.IDEMPOTENCY_KEY_REUSED, ErrorCode.MEMBER_LOCKED, ErrorCode.SAME_ACCOUNT,
            ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.ACCOUNT_FROZEN, ErrorCode.INSUFFICIENT_BALANCE,
            ErrorCode.DAILY_LIMIT_EXCEEDED, ErrorCode.TEMPORARILY_BUSY})
    @PostMapping("/transfers")
    @ApiResponse(responseCode = "201", description = "Created")
    public ResponseEntity<TransferResponse> transfer(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "클라이언트가 만든 UUID. 최대 64자. 같은 요청을 다시 보낼 때는 같은 값을 쓴다",
                    required = true)
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        return transferService.transfer(memberId(jwt), idempotencyKey, request).toResponseEntity();
    }

    @Operation(summary = "거래 단건 조회", description = "거래 당사자만 조회할 수 있다. 상대방의 잔액은 주지 않는다.")
    @ApiErrors(ErrorCode.TRANSACTION_NOT_FOUND)
    @GetMapping("/transactions/{txNo}")
    public TransactionResponse get(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "거래번호") @PathVariable String txNo) {
        return transferService.get(memberId(jwt), txNo);
    }

    private static Long memberId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
