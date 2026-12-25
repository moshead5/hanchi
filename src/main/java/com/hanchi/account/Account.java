package com.hanchi.account;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 잔액을 바꾸려면 반드시 {@link AccountRepository#findByIdForUpdate}로 잠그고 읽어야 한다.
 * balance는 조회 성능을 위한 값이고, 근거는 항상 원장이다.
 */
@Entity
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(updatable = false)
    private Long memberId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, updatable = false, length = 12)
    private String accountNo;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, updatable = false)
    private AccountType type;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private AccountStatus status;

    /** 시스템 계좌는 null */
    private Long balance;

    /** 시스템 계좌는 null */
    private Long dailyLimit;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Account() {
    }

    static Account open(Long memberId, String accountNo, long dailyLimit, LocalDateTime now) {
        Account account = new Account();
        account.memberId = memberId;
        account.accountNo = accountNo;
        account.type = AccountType.USER;
        account.status = AccountStatus.ACTIVE;
        account.balance = 0L;
        account.dailyLimit = dailyLimit;
        account.createdAt = now;
        return account;
    }

    /** 가맹점의 판매 대금 보관 계좌. 결제가 몰려도 줄을 서지 않도록 잔액 없이 원장에만 적는다. */
    static Account openSales(String accountNo, LocalDateTime now) {
        Account account = new Account();
        account.accountNo = accountNo;
        account.type = AccountType.SYSTEM_SALES;
        account.status = AccountStatus.ACTIVE;
        account.createdAt = now;
        return account;
    }

    public void deposit(long amount) {
        balance += amount;
    }

    public void withdraw(long amount) {
        if (balance < amount) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
        }
        balance -= amount;
    }

    public void requireActive() {
        if (status != AccountStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_FROZEN);
        }
    }

    public void changeStatus(AccountStatus status) {
        this.status = status;
    }

    void changeDailyLimit(long dailyLimit) {
        this.dailyLimit = dailyLimit;
    }

    public Long getId() {
        return id;
    }

    public Long getMemberId() {
        return memberId;
    }

    public String getAccountNo() {
        return accountNo;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public Long getBalance() {
        return balance;
    }

    public Long getDailyLimit() {
        return dailyLimit;
    }
}
