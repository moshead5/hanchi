package com.hanchi.ledger;

/** 회원 잔액은 회사가 돌려줘야 할 돈(부채)이므로 늘면 대변(CREDIT), 줄면 차변(DEBIT)이다. */
public enum EntrySide {
    DEBIT, CREDIT
}
