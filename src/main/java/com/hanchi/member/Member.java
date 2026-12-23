package com.hanchi.member;

import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.LocalDateTime;
import java.util.Locale;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private MemberRole role;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private MemberStatus status;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Member() {
    }

    public static Member signUp(String email, String passwordHash, String name, LocalDateTime now) {
        return create(email, passwordHash, name, MemberRole.USER, now);
    }

    static Member admin(String email, String passwordHash, String name, LocalDateTime now) {
        return create(email, passwordHash, name, MemberRole.ADMIN, now);
    }

    private static Member create(
            String email, String passwordHash, String name, MemberRole role, LocalDateTime now) {
        Member member = new Member();
        member.email = normalizeEmail(email);
        member.passwordHash = passwordHash;
        member.name = name;
        member.role = role;
        member.status = MemberStatus.ACTIVE;
        member.createdAt = now;
        return member;
    }

    public static String normalizeEmail(String email) {
        return email.toLowerCase(Locale.ROOT);
    }

    public boolean isLocked() {
        return status == MemberStatus.LOCKED;
    }

    public void requireActive() {
        if (isLocked()) {
            throw new BusinessException(ErrorCode.MEMBER_LOCKED);
        }
    }

    public void changeStatus(MemberStatus status) {
        this.status = status;
    }

    void changeName(String name) {
        this.name = name;
    }

    public void changePassword(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getName() {
        return name;
    }

    public MemberRole getRole() {
        return role;
    }

    public MemberStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
