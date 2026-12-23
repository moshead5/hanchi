package com.hanchi.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @Schema(description = "이메일", example = "a@example.com")
        @NotBlank(message = "이메일을 입력해 주세요.")
        String email,

        @Schema(description = "비밀번호", example = "passw0rd!")
        @NotBlank(message = "비밀번호를 입력해 주세요.")
        String password) {

    @Override
    public String toString() {
        return "LoginRequest[masked]";
    }
}
