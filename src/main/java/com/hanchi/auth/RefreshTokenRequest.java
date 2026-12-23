package com.hanchi.auth;

import jakarta.validation.constraints.NotBlank;

public record RefreshTokenRequest(@NotBlank(message = "토큰을 입력해 주세요.") String refreshToken) {

    @Override
    public String toString() {
        return "RefreshTokenRequest[masked]";
    }
}
