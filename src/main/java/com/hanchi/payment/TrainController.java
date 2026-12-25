package com.hanchi.payment;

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
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 한치에 로그인한 채로 제자리에서 기차표를 살 수 있게 잇는다. */
@Tag(name = ApiTags.TRAIN)
@RestController
@RequestMapping("/api/v1")
public class TrainController {

    private final TrainService trainService;

    TrainController(TrainService trainService) {
        this.trainService = trainService;
    }

    @Operation(summary = "기차표를 살 수 있는지", description = "화면이 기차표 메뉴를 보여줄지 정하는 데 쓴다.")
    @SecurityRequirement(name = OpenApiConfig.BEARER)
    @GetMapping("/train")
    public TrainResponse status() {
        return trainService.status();
    }

    @Operation(summary = "제자리로 가기",
            description = "제자리에 다시 로그인하지 않아도 되는 일회용 주소를 준다. 이 계좌의 체크카드로 결제하며, 카드가 없으면 만든다.")
    @SecurityRequirement(name = OpenApiConfig.BEARER)
    @ApiErrors({ErrorCode.MEMBER_LOCKED, ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.TRAIN_NOT_READY,
            ErrorCode.TEMPORARILY_BUSY})
    @PostMapping("/accounts/{accountNo}/train-login")
    public TrainLoginResponse login(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "본인 계좌번호 12자리") @PathVariable String accountNo) {
        return trainService.login(Long.valueOf(jwt.getSubject()), accountNo, Trial.is(jwt));
    }

    @Operation(summary = "로그인 코드 확인",
            description = "가맹점 서버가 회원의 브라우저에서 받은 코드를 회원 정보로 바꾼다. 코드는 1분 안에 한 번만 쓸 수 있다.")
    @SecurityRequirement(name = OpenApiConfig.MERCHANT)
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.LOGIN_CODE_INVALID, ErrorCode.MEMBER_LOCKED})
    @PostMapping("/merchant-logins")
    public MerchantLoginResponse use(@Valid @RequestBody MerchantLoginRequest request) {
        return trainService.use(request.code());
    }
}
