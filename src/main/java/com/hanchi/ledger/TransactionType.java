package com.hanchi.ledger;

public enum TransactionType {
    CHARGE, TRANSFER, REVERSAL, PAYMENT, REFUND;

    /** 상대방이 회원이 아니라 가맹점인 거래 */
    public boolean withMerchant() {
        return this == PAYMENT || this == REFUND;
    }
}
