package com.hanchi.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record RefreshTokenRequest(
        @Schema(description = "발급받은 Refresh Token", example = "pX3vQ9sT1mZ8kR5wB2nY7cL4hF6jD0gA_eU-iOxVtSs")
        @NotBlank(message = "토큰을 입력해 주세요.")
        String refreshToken) {

    @Override
    public String toString() {
        return "RefreshTokenRequest[masked]";
    }
}
