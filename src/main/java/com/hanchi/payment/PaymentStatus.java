package com.hanchi.payment;

public enum PaymentStatus {
    APPROVED, DECLINED,
    /** 가맹점이 결제 요청이 오기 전에 막은 주문. 늦게 도착한 요청을 거절한다. */
    BLOCKED
}
