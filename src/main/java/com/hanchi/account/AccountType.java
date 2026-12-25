package com.hanchi.account;

public enum AccountType {
    USER, SYSTEM_CASH, SYSTEM_FEE,
    /** 가맹점이 받은 결제 대금을 지급하기 전까지 두는 곳. 가맹점마다 하나 */
    SYSTEM_SALES
}
