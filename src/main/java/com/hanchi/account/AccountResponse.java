package com.hanchi.account;

import io.swagger.v3.oas.annotations.media.Schema;

public record AccountResponse(
        @Schema(description = "계좌번호 12자리", example = "183920475612")
        String accountNo,

        @Schema(description = "현재 잔액(원)", example = "150000")
        long balance,

        @Schema(description = "1일 송금 한도(원)", example = "3000000")
        long dailyLimit,

        @Schema(description = "계좌 상태", example = "ACTIVE")
        AccountStatus status) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getAccountNo(), account.getBalance(), account.getDailyLimit(), account.getStatus());
    }
}
