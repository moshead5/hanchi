package com.hanchi.payment;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface PaymentCardRepository extends JpaRepository<PaymentCard, Long> {

    Optional<PaymentCard> findByAccountId(Long accountId);

    boolean existsByCardNo(String cardNo);

    Optional<PaymentCard> findByCardNo(String cardNo);

    /** 결제할 계좌의 번호. 계좌를 잠그기 전에 줄을 세우는 데만 쓴다. */
    @Query("select a.accountNo from PaymentCard c join Account a on a.id = c.accountId where c.cardNo = :cardNo")
    Optional<String> findAccountNo(String cardNo);
}
