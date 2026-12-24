package com.hanchi.demo;

import io.swagger.v3.oas.annotations.media.Schema;

public record TrialResponse(
        @Schema(description = "체험용 Access Token(JWT). Refresh Token은 주지 않는다", example = "eyJhbGciOiJIUzI1NiJ9...")
        String accessToken,

        @Schema(description = "Access Token 유효 시간(초)", example = "3600")
        long expiresIn,

        @Schema(description = "송금해 볼 수 있는 다른 테스트 회원의 계좌번호. 없으면 null", example = "183920475612")
        String receiverAccountNo) {

    @Override
    public String toString() {
        return "TrialResponse[masked]";
    }
}
