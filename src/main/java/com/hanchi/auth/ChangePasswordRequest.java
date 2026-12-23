package com.hanchi.auth;

import com.hanchi.member.SignUpRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record ChangePasswordRequest(
        @Schema(description = "지금 쓰는 비밀번호", example = "passw0rd!")
        @NotBlank(message = "현재 비밀번호를 입력해 주세요.")
        String currentPassword,

        @Schema(description = "8~64자, 영문과 숫자 포함. 공백과 한글은 쓸 수 없고, 지금 비밀번호와 달라야 함",
                example = "newpassw0rd!")
        @NotNull(message = "새 비밀번호를 입력해 주세요.")
        @Pattern(regexp = SignUpRequest.PASSWORD_PATTERN,
                message = "비밀번호는 영문과 숫자를 포함한 8~64자이며, 공백과 한글은 쓸 수 없습니다.")
        String newPassword) {

    /** 비밀번호가 로그에 남지 않게 한다. */
    @Override
    public String toString() {
        return "ChangePasswordRequest[masked]";
    }
}
