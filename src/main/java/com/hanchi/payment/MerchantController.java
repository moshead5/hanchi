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

/** 관리자 권한은 SecurityConfig가 /api/v1/admin 경로 전체에서 검사한다. */
@Tag(name = ApiTags.ADMIN)
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RestController
@RequestMapping("/api/v1/admin/merchants")
public class MerchantController {

    private final MerchantService merchantService;

    MerchantController(MerchantService merchantService) {
        this.merchantService = merchantService;
    }

    @Operation(summary = "가맹점 목록", description = "체크카드 결제를 받는 가맹점을 먼저 등록한 순서로 조회한다.")
    @GetMapping
    public MerchantListResponse list() {
        return merchantService.list();
    }

    @Operation(summary = "가맹점 등록",
            description = "가맹점과 비밀 키를 만든다. 키는 해시만 저장하므로 이 응답에서만 볼 수 있다. 가맹점의 DB를 비웠으면 "
                    + "주문번호가 겹치지 않도록 새로 등록해야 한다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.ACCOUNT_NOT_FOUND})
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MerchantKeyResponse create(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateMerchantRequest request) {
        return merchantService.create(Long.valueOf(jwt.getSubject()), request);
    }

    @Operation(summary = "가맹점 비밀 키 바꾸기", description = "새 키를 만든다. 옛 키는 바로 쓸 수 없다.")
    @ApiErrors(ErrorCode.MERCHANT_NOT_FOUND)
    @PostMapping("/{merchantId}/key")
    public MerchantKeyResponse reissueKey(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "가맹점 ID") @PathVariable Long merchantId) {
        return merchantService.reissueKey(Long.valueOf(jwt.getSubject()), merchantId);
    }
}
