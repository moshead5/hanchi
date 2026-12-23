package com.hanchi.account;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record ChangeDailyLimitRequest(
        @Schema(description = "새 1일 송금 한도(원). 1~10,000,000", example = "5000000")
        @NotNull(message = "1일 송금 한도를 입력해 주세요.")
        Long dailyLimit,

        @Schema(description = "로그인 비밀번호. 지금 한도보다 올릴 때만 필요", example = "passw0rd!")
        String password) {

    /** 비밀번호가 로그에 남지 않게 한다. */
    @Override
    public String toString() {
        return "ChangeDailyLimitRequest[masked]";
    }
}
