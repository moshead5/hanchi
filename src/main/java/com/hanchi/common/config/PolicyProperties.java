package com.hanchi.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 금액과 한도 정책. 금액은 모두 원 단위 정수다. */
@ConfigurationProperties("hanchi.policy")
public record PolicyProperties(
        long maxChargeAmount,
        long maxTransferAmount,
        long maxPaymentAmount,
        long defaultDailyLimit,
        long maxDailyLimit,
        int maxAccountsPerMember,
        int maxSchedulesPerAccount,
        int holderLookupsPerMinute) {
}
