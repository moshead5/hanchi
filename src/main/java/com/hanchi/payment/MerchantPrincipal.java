package com.hanchi.payment;

/** 비밀 키로 확인한 가맹점 */
public record MerchantPrincipal(Long id, String name, Long salesAccountId) {
}
