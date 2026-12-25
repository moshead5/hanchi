package com.hanchi.notification;

/** 새 알림은 여기에 종류를 추가하고, 일이 일어난 트랜잭션에서 {@link Notifier}를 부르면 된다. */
public enum NotificationType {

    TRANSFER_RECEIVED("입금"),
    /** 내가 보낸 송금이 취소되어 돈이 돌아왔다. */
    TRANSFER_REFUNDED("송금 취소"),
    /** 내가 받은 송금이 취소되어 돈이 나갔다. */
    TRANSFER_TAKEN_BACK("송금 취소"),
    PAYMENT_APPROVED("결제"),
    PAYMENT_REFUNDED("환불"),
    PAYOUT_RECEIVED("결제 대금"),
    /** 예약 송금이나 자동이체를 제때 보내지 못했다. 오늘 안에 다시 시도한다. */
    SCHEDULE_DELAYED("송금 지연"),
    /** 예약 송금이나 자동이체를 끝내 보내지 못했다. */
    SCHEDULE_FAILED("송금 실패");

    private final String title;

    NotificationType(String title) {
        this.title = title;
    }

    String title() {
        return title;
    }
}
