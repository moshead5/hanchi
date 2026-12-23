package com.hanchi.settlement;

/** FAILED는 도중에 멈춘 것이라 이어서 실행하고, MISMATCH는 끝까지 했지만 돈이 맞지 않은 것이라 사람이 확인해야 한다. */
public enum SettlementStatus {
    RUNNING, COMPLETED, MISMATCH, FAILED
}
