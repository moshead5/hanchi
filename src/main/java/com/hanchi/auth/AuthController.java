package com.hanchi.auth;

import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.common.ratelimit.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.MEMBER)
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final LoginRateLimit loginRateLimit;
    private final ClientIpResolver clientIpResolver;

    AuthController(AuthService authService, LoginRateLimit loginRateLimit, ClientIpResolver clientIpResolver) {
        this.authService = authService;
        this.loginRateLimit = loginRateLimit;
        this.clientIpResolver = clientIpResolver;
    }

    @Operation(summary = "로그인", description = "Access Token은 15분, Refresh Token은 14일 동안 유효하다. "
                    + "연달아 5번 틀리면 15분 동안 막고, 한 IP에서 분당 20번까지 받는다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.LOGIN_FAILED, ErrorCode.MEMBER_LOCKED,
            ErrorCode.TOO_MANY_REQUESTS})
    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        String clientIp = clientIpResolver.resolve(httpRequest);
        loginRateLimit.acquire(clientIp, request.email());
        TokenResponse response = authService.login(request);
        loginRateLimit.succeeded(clientIp, request.email());
        return response;
    }

    @Operation(summary = "토큰 다시 받기",
            description = "기존 Refresh Token은 바로 못 쓰게 한다. 못 쓰게 된 토큰이 다시 들어오면 그 회원의 토큰을 모두 못 쓰게 한다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.TOKEN_INVALID})
    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return authService.refresh(request.refreshToken());
    }

    @Operation(summary = "비밀번호 변경",
            description = "지금 비밀번호를 확인하고 바꾼다. 모든 기기의 Refresh Token을 없애고 이 기기가 쓸 토큰을 새로 준다. "
                    + "다른 기기는 가지고 있던 Access Token이 만료되면(최대 15분) 로그아웃된다. "
                    + "1일 한도를 올릴 때와 합쳐 연달아 5번 틀리면 15분 동안 막는다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.PASSWORD_MISMATCH, ErrorCode.MEMBER_LOCKED,
            ErrorCode.TOO_MANY_REQUESTS, ErrorCode.TEMPORARILY_BUSY})
    @SecurityRequirement(name = OpenApiConfig.BEARER)
    @PutMapping("/password")
    public TokenResponse changePassword(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChangePasswordRequest request) {
        return authService.changePassword(Long.valueOf(jwt.getSubject()), request);
    }

    @Operation(summary = "로그아웃", description = "보낸 Refresh Token을 못 쓰게 한다.")
    @ApiErrors(ErrorCode.INVALID_REQUEST)
    @SecurityRequirement(name = OpenApiConfig.BEARER)
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody RefreshTokenRequest request) {
        authService.logout(Long.valueOf(jwt.getSubject()), request.refreshToken());
    }
}
