package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record MerchantLoginRequest(
        @Schema(description = "회원의 브라우저가 가져온 로그인 코드", example = "9f2c...")
        @NotBlank(message = "로그인 코드를 입력해 주세요.")
        String code) {

    @Override
    public String toString() {
        return "MerchantLoginRequest[***]";
    }
}
