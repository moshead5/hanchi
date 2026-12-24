package com.hanchi.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 회원에게 보여주는 알림. 문구는 만들 때 정해지고, 바뀌는 것은 읽은 시각뿐이다. */
@Entity
class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 36)
    private String eventId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private NotificationType type;

    @Column(nullable = false)
    private Long memberId;

    private Long accountId;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false)
    private String body;

    /** 아직 안 읽었으면 null */
    private LocalDateTime readAt;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    protected Notification() {
    }

    Notification(String eventId, NotificationType type, Long memberId, Long accountId, String title, String body,
            LocalDateTime now) {
        this.eventId = eventId;
        this.type = type;
        this.memberId = memberId;
        this.accountId = accountId;
        this.title = title;
        this.body = body;
        this.createdAt = now;
    }
}
