package com.hanchi.transfer;

import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    @Operation(summary = "충전", description = "가상 머니를 충전한다. 실제 결제 연동은 없다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.ACCOUNT_FROZEN,
            ErrorCode.TEMPORARILY_BUSY})
    @PostMapping("/charges")
    @ResponseStatus(HttpStatus.CREATED)
    public ChargeResponse charge(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChargeRequest request) {
        return chargeService.charge(memberId(jwt), request);
    }

    @Operation(summary = "송금",
            description = "건당 수수료 500원은 보내는 사람이 부담한다. 1일 한도에는 수수료를 뺀 송금액만 더한다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.SAME_ACCOUNT, ErrorCode.ACCOUNT_NOT_FOUND,
            ErrorCode.ACCOUNT_FROZEN, ErrorCode.INSUFFICIENT_BALANCE, ErrorCode.DAILY_LIMIT_EXCEEDED,
            ErrorCode.TEMPORARILY_BUSY})
    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public TransferResponse transfer(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody TransferRequest request) {
        return transferService.transfer(memberId(jwt), request);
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
