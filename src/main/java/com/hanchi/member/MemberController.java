package com.hanchi.member;

import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.common.ratelimit.ClientIpResolver;
import com.hanchi.common.ratelimit.RateLimitProperties;
import com.hanchi.common.ratelimit.RateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Clock;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.MEMBER)
@RestController
@RequestMapping("/api/v1/members")
public class MemberController {

    private final MemberService memberService;
    private final ClientIpResolver clientIpResolver;
    private final RateLimiter signUpLimiter;

    public MemberController(MemberService memberService, ClientIpResolver clientIpResolver,
            RateLimitProperties rateLimit, Clock clock) {
        this.memberService = memberService;
        this.clientIpResolver = clientIpResolver;
        this.signUpLimiter = new RateLimiter(rateLimit.signUpPerIp().limit(), rateLimit.signUpPerIp().window(), clock);
    }

    @Operation(summary = "회원가입", description = "비밀번호는 BCrypt로 해시해 저장한다. 한 IP에서 시간당 10번까지 받는다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.EMAIL_DUPLICATED, ErrorCode.TOO_MANY_REQUESTS})
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SignUpResponse signUp(@Valid @RequestBody SignUpRequest request, HttpServletRequest httpRequest) {
        signUpLimiter.acquire(clientIpResolver.resolve(httpRequest));
        return memberService.signUp(request);
    }

    @Operation(summary = "내 정보", description = "로그인한 회원의 이름, 이메일, 권한, 가입 시각을 조회한다.")
    @SecurityRequirement(name = OpenApiConfig.BEARER)
    @GetMapping("/me")
    public MyInfoResponse me(@AuthenticationPrincipal Jwt jwt) {
        return memberService.getMyInfo(Long.valueOf(jwt.getSubject()));
    }

    @Operation(summary = "내 정보 수정",
            description = "이름을 바꾼다. 이메일은 로그인 아이디라 바꿀 수 없다. 지난 거래에는 거래 당시 이름이 그대로 나온다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.MEMBER_LOCKED, ErrorCode.TEMPORARILY_BUSY})
    @SecurityRequirement(name = OpenApiConfig.BEARER)
    @PatchMapping("/me")
    public MyInfoResponse changeMe(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChangeMyInfoRequest request) {
        return memberService.changeMyInfo(Long.valueOf(jwt.getSubject()), request);
    }
}
