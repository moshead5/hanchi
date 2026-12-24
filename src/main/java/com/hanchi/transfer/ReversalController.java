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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 권한은 SecurityConfig가 /api/v1/admin 경로 전체에서 검사한다. */
@Tag(name = ApiTags.ADMIN)
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RestController
@RequestMapping("/api/v1/admin")
public class ReversalController {

    private final ReversalService reversalService;

    ReversalController(ReversalService reversalService) {
        this.reversalService = reversalService;
    }

    @Operation(summary = "송금 취소",
            description = "원래 거래는 고치지 않고 반대 거래를 추가해 돈을 되돌린다. 거래당 한 번만 할 수 있고, 충전과 취소 거래는 취소할 수 없다. "
                    + "받은 사람의 잔액이 부족하면 거절한다. 정지된 계좌의 송금도 취소할 수 있다. "
                    + "취소해도 보낸 날에 쓴 1일 송금 한도는 돌아오지 않는다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.TRANSACTION_NOT_FOUND, ErrorCode.NOT_REVERSIBLE,
            ErrorCode.ALREADY_REVERSED, ErrorCode.INSUFFICIENT_BALANCE, ErrorCode.TEMPORARILY_BUSY})
    @PostMapping("/transactions/{txNo}/reversal")
    @ResponseStatus(HttpStatus.CREATED)
    public ReverseTransferResponse reverse(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "취소할 송금의 거래번호") @PathVariable String txNo,
            @Valid @RequestBody ReverseTransferRequest request) {
        return reversalService.reverse(Long.valueOf(jwt.getSubject()), txNo, request);
    }
}
