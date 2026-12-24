package com.hanchi.notification;

import java.time.LocalDateTime;

/** accountNo는 관련 계좌가 없으면 null */
record NotificationRow(Long id, NotificationType type, String title, String body, String accountNo,
        LocalDateTime readAt, LocalDateTime createdAt) {
}
