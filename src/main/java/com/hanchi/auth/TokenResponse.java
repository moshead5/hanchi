package com.hanchi.auth;

public record TokenResponse(String accessToken, String refreshToken, long expiresIn) {

    @Override
    public String toString() {
        return "TokenResponse[masked]";
    }
}
