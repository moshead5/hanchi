package com.hanchi.settlement;

public enum CheckType {
    /** 거래마다 차변 합 = 대변 합 = 거래 금액 */
    V1,
    /** 계산한 마감 잔액 = 그날 마지막 분개의 거래 후 잔액 */
    V2,
    /** 지금 잔액 = 마지막 분개의 거래 후 잔액 */
    V3,
    /** 시스템 현금 = 회원 잔액 합 + 수수료 */
    V4
}
