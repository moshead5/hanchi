package com.hanchi.account;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AccountRepository extends JpaRepository<Account, Long> {

    boolean existsByAccountNo(String accountNo);

    int countByMemberId(Long memberId);

    List<Account> findByMemberIdOrderById(Long memberId);

    Optional<Account> findByAccountNoAndMemberId(String accountNo, Long memberId);

    /** 락을 잡기 전에 엔티티를 읽으면 옛 잔액이 1차 캐시에 남으므로 ID만 조회한다. */
    @Query("select a.id from Account a where a.accountNo = :accountNo and a.memberId = :memberId")
    Optional<Long> findOwnedId(String accountNo, Long memberId);

    /** 시스템 계좌로는 입금할 수 없도록 회원 계좌만 찾는다. */
    @Query("""
            select a.id from Account a
            where a.accountNo = :accountNo and a.type = com.hanchi.account.AccountType.USER""")
    Optional<Long> findUserAccountId(String accountNo);

    @Query("select a.id from Account a where a.type = :type")
    Long findIdByType(AccountType type);

    @Query("select m.name from Account a join Member m on m.id = a.memberId where a.accountNo = :accountNo")
    Optional<String> findHolderName(String accountNo);

    @Query("select a.memberId from Account a where a.accountNo = :accountNo")
    Optional<Long> findOwnerId(String accountNo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(Long id);
}
