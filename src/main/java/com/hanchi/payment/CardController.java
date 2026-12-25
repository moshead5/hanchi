package com.hanchi.payment;

import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.CARD)
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RestController
@RequestMapping("/api/v1/accounts/{accountNo}/card")
public class CardController {

    private final CardService cardService;

    CardController(CardService cardService) {
        this.cardService = cardService;
    }

    @Operation(summary = "내 체크카드", description = "계좌에 딸린 카드의 번호와 상태를 조회한다.")
    @ApiErrors({ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.CARD_NOT_FOUND})
    @GetMapping
    public CardResponse get(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "본인 계좌번호 12자리") @PathVariable String accountNo) {
        return cardService.get(memberId(jwt), accountNo);
    }

    @Operation(summary = "체크카드 만들기",
            description = "계좌마다 한 장. 가맹점에서 이 번호로 결제하면 계좌에서 바로 돈이 나간다. 이미 있으면 그 카드를 준다.")
    @ApiErrors({ErrorCode.MEMBER_LOCKED, ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.TEMPORARILY_BUSY})
    @PostMapping
    public CardResponse issue(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "본인 계좌번호 12자리") @PathVariable String accountNo) {
        return cardService.issue(memberId(jwt), accountNo);
    }

    @Operation(summary = "카드번호 바꾸기",
            description = "번호가 새어 나갔을 때 쓴다. 옛 번호로는 바로 결제할 수 없고, 옛 번호로 한 결제의 환불은 계좌로 그대로 돌아온다.")
    @ApiErrors({ErrorCode.MEMBER_LOCKED, ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.CARD_NOT_FOUND,
            ErrorCode.TEMPORARILY_BUSY})
    @PostMapping("/reissue")
    public CardResponse reissue(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "본인 계좌번호 12자리") @PathVariable String accountNo) {
        return cardService.reissue(memberId(jwt), accountNo);
    }

    @Operation(summary = "카드 정지·정지 풀기", description = "정지하면 결제만 막힌다. 송금과 환불은 그대로 된다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.MEMBER_LOCKED, ErrorCode.ACCOUNT_NOT_FOUND,
            ErrorCode.CARD_NOT_FOUND, ErrorCode.TEMPORARILY_BUSY})
    @PatchMapping("/status")
    public CardResponse changeStatus(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "본인 계좌번호 12자리") @PathVariable String accountNo,
            @Valid @RequestBody ChangeCardStatusRequest request) {
        return cardService.changeStatus(memberId(jwt), accountNo, request.status());
    }

    private static Long memberId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
