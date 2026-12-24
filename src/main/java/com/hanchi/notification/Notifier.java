package com.hanchi.notification;

import java.time.LocalDateTime;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 알릴 일과 알림이 함께 저장되거나 함께 취소되도록, 그 일을 처리하는 트랜잭션 안에서만 부를 수 있다.
 * 그래서 송금은 됐는데 알림이 빠지거나, 송금은 취소됐는데 알림만 가는 일이 없다.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class Notifier {

    private final NotificationRepository repository;

    Notifier(NotificationRepository repository) {
        this.repository = repository;
    }

    /**
     * @param eventId 무슨 일인지 구분하는 값. 영문과 숫자로 최대 36자이고, 거래면 거래번호를 쓴다.
     *                같은 일을 같은 회원에게 두 번 알리려 하면 DB가 막는다.
     * @param accountId 알림에서 거래 내역을 열어 볼 계좌. 없으면 null
     * @param body 최대 255자
     */
    public void send(Long memberId, NotificationType type, String eventId, Long accountId, String body,
            LocalDateTime now) {
        repository.save(new Notification(eventId, type, memberId, accountId, type.title(), body, now));
    }
}
