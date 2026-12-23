package com.hanchi.member;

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
import org.springframework.web.bind.annotation.GetMapping;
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

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    @Operation(summary = "회원가입", description = "비밀번호는 BCrypt로 해시해 저장한다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.EMAIL_DUPLICATED})
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SignUpResponse signUp(@Valid @RequestBody SignUpRequest request) {
        return memberService.signUp(request);
    }

    @Operation(summary = "내 정보", description = "로그인한 회원의 이름, 이메일, 권한을 조회한다.")
    @SecurityRequirement(name = OpenApiConfig.BEARER)
    @GetMapping("/me")
    public MyInfoResponse me(@AuthenticationPrincipal Jwt jwt) {
        return memberService.getMyInfo(Long.valueOf(jwt.getSubject()));
    }
}
