package com.hanchi.account;

import io.swagger.v3.oas.annotations.media.Schema;

public record AccountDetailResponse(
        @Schema(description = "계좌번호 12자리", example = "183920475612")
        String accountNo,

        @Schema(description = "현재 잔액(원)", example = "150000")
        long balance,

        @Schema(description = "1일 송금 한도(원)", example = "3000000")
        long dailyLimit,

        @Schema(description = "오늘 더 보낼 수 있는 금액(원). 수수료 제외", example = "2950000")
        long remainingLimit,

        @Schema(description = "계좌 상태", example = "ACTIVE")
        AccountStatus status) {

    /** 한도를 이미 보낸 금액보다 낮게 바꿨으면 남은 한도는 0이다. */
    static AccountDetailResponse of(Account account, long usedToday) {
        return new AccountDetailResponse(account.getAccountNo(), account.getBalance(), account.getDailyLimit(),
                Math.max(0, account.getDailyLimit() - usedToday), account.getStatus());
    }
}
