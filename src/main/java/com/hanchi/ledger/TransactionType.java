package com.hanchi.ledger;

public enum TransactionType {
    CHARGE, TRANSFER, REVERSAL, PAYMENT, REFUND,
    /** 모인 결제 대금을 가맹점의 계좌로 지급 */
    PAYOUT;

    /** 상대방이 회원이 아니라 가맹점인 거래 */
    public boolean withMerchant() {
        return this == PAYMENT || this == REFUND || this == PAYOUT;
    }
}
