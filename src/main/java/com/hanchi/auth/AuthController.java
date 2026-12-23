package com.hanchi.auth;

import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.MEMBER)
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @Operation(summary = "로그인", description = "Access Token은 15분, Refresh Token은 14일 동안 유효하다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.LOGIN_FAILED, ErrorCode.MEMBER_LOCKED})
    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @Operation(summary = "토큰 재발급",
            description = "기존 Refresh Token은 즉시 폐기한다. 폐기된 토큰이 다시 들어오면 그 회원의 토큰을 모두 폐기한다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.TOKEN_INVALID})
    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return authService.refresh(request.refreshToken());
    }

    @Operation(summary = "로그아웃", description = "전달한 Refresh Token을 폐기한다.")
    @ApiErrors(ErrorCode.INVALID_REQUEST)
    @SecurityRequirement(name = OpenApiConfig.BEARER)
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody RefreshTokenRequest request) {
        authService.logout(Long.valueOf(jwt.getSubject()), request.refreshToken());
    }
}
