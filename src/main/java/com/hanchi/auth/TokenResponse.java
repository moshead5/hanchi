package com.hanchi.auth;

import io.swagger.v3.oas.annotations.media.Schema;

public record TokenResponse(
        @Schema(description = "Access Token(JWT)", example = "eyJhbGciOiJIUzI1NiJ9...")
        String accessToken,

        @Schema(description = "Refresh Token", example = "pX3vQ9sT1mZ8kR5wB2nY7cL4hF6jD0gA_eU-iOxVtSs")
        String refreshToken,

        @Schema(description = "Access Token 유효 시간(초)", example = "900")
        long expiresIn) {

    @Override
    public String toString() {
        return "TokenResponse[masked]";
    }
}
